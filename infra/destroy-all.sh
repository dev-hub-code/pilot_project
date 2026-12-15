#!/usr/bin/env bash
# Deletes every AWS resource SeaLease runs, so nothing keeps billing:
#   the Lightsail server and static IP, the RDS database and its backups, both S3 buckets (every object version),
#   the IAM users and keys, the SES identities, leftover database snapshots (e.g. sealease-dev-db-final),
#   and Lightsail's VPC peering.
# The monthly budget is kept (budgets are free and it emails you if anything is still billing); --delete-budget removes it too.
#
# THIS CANNOT BE UNDONE. The database is deleted WITHOUT a final snapshot (a snapshot would keep billing), and
# investors' documents are deleted with the bucket. Use --backup DIR first if you may ever need the data.
#
# Usage:
#   infra/destroy-all.sh                      # dry run: shows what would be deleted, changes nothing
#   infra/destroy-all.sh --backup ~/sealease-backup --yes
#   infra/destroy-all.sh --yes [--delete-budget]
set -euo pipefail

REGION="${AWS_REGION:-ap-south-1}"
NAME="sealease"
TF_DIR="$(cd "$(dirname "$0")/lightsail" && pwd)"
APPLY=false
DELETE_BUDGET=false
BACKUP_DIR=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --yes) APPLY=true ;;
    --delete-budget) DELETE_BUDGET=true ;;
    --backup) BACKUP_DIR="${2:?--backup needs a directory}"; shift ;;
    -h|--help) sed -n '2,15p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1" >&2; exit 2 ;;
  esac
  shift
done

for tool in aws terraform jq; do
  command -v "$tool" >/dev/null || { echo "Missing $tool" >&2; exit 1; }
done

ACCOUNT="$(aws sts get-caller-identity --query Account --output text)"
DOCS_BUCKET="$NAME-dev-documents-$ACCOUNT"
BACKUPS_BUCKET="$NAME-dev-db-backups-$ACCOUNT"
DB_ID="$NAME-prod"   # rds.tf: identifier = "${local.name}-prod"
LS_INSTANCE="$NAME-dev"

step() { printf '\n==> %s\n' "$*"; }
# Runs a command, or only prints it in a dry run.
run() {
  if $APPLY; then "$@"; else printf '    would run: %s\n' "$*" >&2; fi
}
exists_bucket() { aws s3api head-bucket --bucket "$1" >/dev/null 2>&1; }

# Deletes every object, old version and delete marker, so the bucket itself can be deleted.
empty_bucket() {
  local bucket="$1" batch
  exists_bucket "$bucket" || { echo "    $bucket: already gone"; return; }
  if ! $APPLY; then echo "    would empty s3://$bucket (all versions)"; return; fi
  echo "    emptying s3://$bucket"
  while :; do
    batch="$(aws s3api list-object-versions --bucket "$bucket" --max-items 1000 --output json \
      | jq -c '{Objects: ([.Versions[]?, .DeleteMarkers[]?] | map({Key, VersionId})), Quiet: true}')"
    [[ "$(jq '.Objects | length' <<<"$batch")" == 0 ]] && break
    aws s3api delete-objects --bucket "$bucket" --delete "$batch" >/dev/null
  done
}

echo "AWS account: $ACCOUNT   region: $REGION   mode: $($APPLY && echo DELETE || echo 'dry run')"

if $APPLY; then
  echo
  echo "This permanently deletes the SeaLease database, documents, server and backups in account $ACCOUNT."
  read -r -p "Type the account id ($ACCOUNT) to continue: " answer
  [[ "$answer" == "$ACCOUNT" ]] || { echo "Cancelled."; exit 1; }
fi

# 1. Optional local copy of everything in S3 (documents + nightly database dumps).
if [[ -n "$BACKUP_DIR" ]]; then
  step "Backing up S3 to $BACKUP_DIR"
  for b in "$DOCS_BUCKET" "$BACKUPS_BUCKET"; do
    exists_bucket "$b" && run aws s3 sync "s3://$b" "$BACKUP_DIR/$b" --only-show-errors
  done
fi

# 2. Stop the server first so nothing writes to the database or buckets while they are deleted.
step "Stopping the Lightsail server"
if aws lightsail get-instance --region "$REGION" --instance-name "$LS_INSTANCE" >/dev/null 2>&1; then
  run aws lightsail stop-instance --region "$REGION" --instance-name "$LS_INSTANCE" --force >/dev/null
else
  echo "    already gone"
fi

# 3. Database: turn off deletion protection, delete with no final snapshot and no retained backups.
step "Deleting RDS database $DB_ID"
if aws rds describe-db-instances --region "$REGION" --db-instance-identifier "$DB_ID" >/dev/null 2>&1; then
  run aws rds modify-db-instance --region "$REGION" --db-instance-identifier "$DB_ID" \
    --no-deletion-protection --apply-immediately >/dev/null
  run aws rds delete-db-instance --region "$REGION" --db-instance-identifier "$DB_ID" \
    --skip-final-snapshot --delete-automated-backups >/dev/null
  if $APPLY; then
    echo "    waiting for deletion (5-15 minutes)..."
    aws rds wait db-instance-deleted --region "$REGION" --db-instance-identifier "$DB_ID"
  fi
else
  echo "    already gone"
fi

# 4. Buckets must be empty before Terraform can delete them.
step "Emptying S3 buckets"
empty_bucket "$DOCS_BUCKET"
empty_bucket "$BACKUPS_BUCKET"

# 5. Everything else Terraform created (server, static IP, buckets, IAM users, SES domain, security group, ...).
step "terraform destroy in infra/lightsail"
if [[ -f "$TF_DIR/terraform.tfstate" ]]; then
  terraform -chdir="$TF_DIR" init -input=false >/dev/null
  if ! $DELETE_BUDGET && terraform -chdir="$TF_DIR" state list 2>/dev/null | grep -qx 'aws_budgets_budget.monthly'; then
    echo "    keeping the budget (free): removing it from Terraform's state only"
    run terraform -chdir="$TF_DIR" state rm aws_budgets_budget.monthly
  fi
  if $APPLY; then
    terraform -chdir="$TF_DIR" destroy -auto-approve -input=false
  else
    terraform -chdir="$TF_DIR" plan -destroy -input=false -refresh=false -no-color 2>&1 | grep -E '# .* will be destroyed|Error' || true
  fi
else
  echo "    no Terraform state found; skipping"
fi

# 6. Things Terraform does not track but that still bill or linger. Only SeaLease's own (names starting with
# "sealease", SES identities containing it): anything else in the account is left alone.
step "Deleting leftovers Terraform does not track"

for snap in $(aws lightsail get-relational-database-snapshots --region "$REGION" \
    --query "relationalDatabaseSnapshots[?starts_with(name, '$NAME')].name" --output text); do
  echo "    Lightsail database snapshot $snap"
  run aws lightsail delete-relational-database-snapshot --region "$REGION" --relational-database-snapshot-name "$snap" >/dev/null
done

for db in $(aws lightsail get-relational-databases --region "$REGION" --query "relationalDatabases[?starts_with(name, '$NAME')].name" --output text); do
  echo "    Lightsail database $db"
  run aws lightsail delete-relational-database --region "$REGION" --relational-database-name "$db" --skip-final-snapshot >/dev/null
done

for snap in $(aws lightsail get-instance-snapshots --region "$REGION" --query "instanceSnapshots[?starts_with(name, '$NAME')].name" --output text); do
  echo "    Lightsail server snapshot $snap"
  run aws lightsail delete-instance-snapshot --region "$REGION" --instance-snapshot-name "$snap" >/dev/null
done

for ip in $(aws lightsail get-static-ips --region "$REGION" --query "staticIps[?!isAttached && starts_with(name, '$NAME')].name" --output text); do
  echo "    unattached Lightsail static IP $ip"
  run aws lightsail release-static-ip --region "$REGION" --static-ip-name "$ip" >/dev/null
done

for snap in $(aws rds describe-db-snapshots --region "$REGION" --snapshot-type manual \
    --query "DBSnapshots[?starts_with(DBSnapshotIdentifier, '$NAME')].DBSnapshotIdentifier" --output text); do
  echo "    RDS snapshot $snap"
  run aws rds delete-db-snapshot --region "$REGION" --db-snapshot-identifier "$snap" >/dev/null
done

for arn in $(aws rds describe-db-instance-automated-backups --region "$REGION" \
    --query "DBInstanceAutomatedBackups[?starts_with(DBInstanceIdentifier, '$NAME')].DBInstanceAutomatedBackupsArn" --output text); do
  echo "    retained RDS backups $arn"
  run aws rds delete-db-instance-automated-backup --region "$REGION" --db-instance-automated-backups-arn "$arn" >/dev/null
done

for identity in $(aws sesv2 list-email-identities --region "$REGION" --query "EmailIdentities[?contains(IdentityName, '$NAME')].IdentityName" --output text); do
  echo "    SES identity $identity"
  run aws sesv2 delete-email-identity --region "$REGION" --email-identity "$identity"
done

if [[ "$(aws lightsail is-vpc-peered --region "$REGION" --query isPeered --output text)" == "True" ]]; then
  echo "    Lightsail VPC peering"
  run aws lightsail unpeer-vpc --region "$REGION" >/dev/null
fi

# 7. Report anything billable still left, in every region.
step "Checking every region for billable resources still left"
left=0
for r in $(aws ec2 describe-regions --query 'Regions[].RegionName' --output text); do
  found="$(
    {
      aws lightsail get-instances --region "$r" --query 'instances[].[`lightsail server`, name]' --output text 2>/dev/null
      aws lightsail get-relational-databases --region "$r" --query 'relationalDatabases[].[`lightsail db`, name]' --output text 2>/dev/null
      aws lightsail get-relational-database-snapshots --region "$r" --query 'relationalDatabaseSnapshots[].[`lightsail db snapshot`, name]' --output text 2>/dev/null
      aws lightsail get-static-ips --region "$r" --query 'staticIps[].[`lightsail static ip`, name]' --output text 2>/dev/null
      aws rds describe-db-instances --region "$r" --query 'DBInstances[].[`rds`, DBInstanceIdentifier, DBInstanceStatus]' --output text 2>/dev/null
      aws rds describe-db-snapshots --region "$r" --snapshot-type manual --query 'DBSnapshots[].[`rds snapshot`, DBSnapshotIdentifier]' --output text 2>/dev/null
      aws ec2 describe-instances --region "$r" --filters Name=instance-state-name,Values=pending,running,stopping,stopped \
        --query 'Reservations[].Instances[].["ec2", InstanceId]' --output text 2>/dev/null
      aws ec2 describe-volumes --region "$r" --query 'Volumes[].[`ebs volume`, VolumeId]' --output text 2>/dev/null
      aws ec2 describe-addresses --region "$r" --query 'Addresses[].[`elastic ip`, PublicIp]' --output text 2>/dev/null
      aws ec2 describe-nat-gateways --region "$r" --filter Name=state,Values=pending,available \
        --query 'NatGateways[].[`nat gateway`, NatGatewayId]' --output text 2>/dev/null
      aws elbv2 describe-load-balancers --region "$r" --query 'LoadBalancers[].[`load balancer`, LoadBalancerName]' --output text 2>/dev/null
    } | grep -v '^$' || true
  )"
  if [[ -n "$found" ]]; then
    left=1
    sed "s/^/    [$r] /" <<<"$found"
  fi
done
if $APPLY; then
  if [[ $left == 0 ]]; then echo "    nothing billable left"; else echo "    ^ still present (an RDS 'deleting' entry finishes on its own)"; fi
  aws s3api list-buckets --query 'Buckets[].Name' --output text | tr '\t' '\n' | sed 's/^/    s3 bucket still present: /' | grep . || true
else
  echo
  echo "Dry run only: nothing was changed. Re-run with --yes (and --backup DIR if you want a copy) to delete."
fi
