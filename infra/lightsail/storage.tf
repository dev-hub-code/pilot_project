# Two private S3 buckets: investors' documents (KYC, bank proofs, ticket attachments, plan photos), and the nightly
# database backups (backup-db.sh) with the server logs (archive-logs.sh). Each has its own IAM user with only what it needs: the API reads and writes
# documents; the backup jobs can add files but never read or delete them, so a leaked backup key cannot erase or leak
# the backups. Bucket names carry the account id, as S3 names are global.
data "aws_caller_identity" "current" {}

locals {
  documents_bucket = "${local.name}-dev-documents-${data.aws_caller_identity.current.account_id}"
  backups_bucket   = "${local.name}-dev-db-backups-${data.aws_caller_identity.current.account_id}"
  buckets          = { documents = aws_s3_bucket.documents, backups = aws_s3_bucket.backups }
}

variable "backup_retention_days" {
  description = "Database dumps older than this are deleted."
  type        = number
  default     = 14
}

variable "log_retention_days" {
  description = "Archived server logs older than this are deleted."
  type        = number
  default     = 400
  validation {
    condition     = var.log_retention_days >= 365
    error_message = "India's DPDP Rules, 2025 (rule 6) require logs to be kept for at least a year."
  }
}

resource "aws_s3_bucket" "documents" {
  bucket = local.documents_bucket
}

# Overwritten or deleted files can be recovered for 30 days.
resource "aws_s3_bucket_versioning" "documents" {
  bucket = aws_s3_bucket.documents.id
  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_lifecycle_configuration" "documents" {
  bucket     = aws_s3_bucket.documents.id
  depends_on = [aws_s3_bucket_versioning.documents]
  rule {
    id     = "expire-old-versions"
    status = "Enabled"
    filter {}
    noncurrent_version_expiration {
      noncurrent_days = 30
    }
    abort_incomplete_multipart_upload {
      days_after_initiation = 1
    }
  }
}

resource "aws_s3_bucket" "backups" {
  bucket = local.backups_bucket
}

# Versioned too, because adding a file under an existing name replaces it: a leaked backup key could otherwise erase
# the backups by writing over them. The replaced versions stay recoverable for 30 days.
resource "aws_s3_bucket_versioning" "backups" {
  bucket = aws_s3_bucket.backups.id
  versioning_configuration {
    status = "Enabled"
  }
}

resource "aws_s3_bucket_lifecycle_configuration" "backups" {
  bucket     = aws_s3_bucket.backups.id
  depends_on = [aws_s3_bucket_versioning.backups]
  rule {
    id     = "expire-old-dumps"
    status = "Enabled"
    filter {
      prefix = "daily/"
    }
    expiration {
      days = var.backup_retention_days
    }
  }
  rule {
    id     = "expire-old-logs"
    status = "Enabled"
    filter {
      prefix = "logs/"
    }
    expiration {
      days = var.log_retention_days
    }
  }
  rule {
    id     = "abort-incomplete-uploads"
    status = "Enabled"
    filter {}
    abort_incomplete_multipart_upload {
      days_after_initiation = 1
    }
  }
  # Expired and overwritten files are kept as old versions for 30 days, then deleted (with their delete markers).
  rule {
    id     = "expire-old-versions"
    status = "Enabled"
    filter {}
    noncurrent_version_expiration {
      noncurrent_days = 30
    }
    expiration {
      expired_object_delete_marker = true
    }
  }
}

resource "aws_s3_bucket_public_access_block" "private" {
  for_each                = local.buckets
  bucket                  = each.value.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_ownership_controls" "private" {
  for_each = local.buckets
  bucket   = each.value.id
  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "private" {
  for_each = local.buckets
  bucket   = each.value.id
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

# Refuse any request not made over HTTPS.
resource "aws_s3_bucket_policy" "tls_only" {
  for_each = local.buckets
  bucket   = each.value.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Sid       = "DenyInsecureTransport"
      Effect    = "Deny"
      Principal = "*"
      Action    = "s3:*"
      Resource  = [each.value.arn, "${each.value.arn}/*"]
      Condition = { Bool = { "aws:SecureTransport" = "false" } }
    }]
  })
  depends_on = [aws_s3_bucket_public_access_block.private]
}

resource "aws_iam_user" "documents" {
  name = "${local.name}-dev-documents"
}

resource "aws_iam_user_policy" "documents" {
  name = "read-write-documents"
  user = aws_iam_user.documents.name
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["s3:GetObject", "s3:PutObject", "s3:DeleteObject"]
      Resource = "${aws_s3_bucket.documents.arn}/*"
    }]
  })
}

resource "aws_iam_access_key" "documents" {
  user = aws_iam_user.documents.name
}

resource "aws_iam_user" "backups" {
  name = "${local.name}-dev-db-backup"
}

resource "aws_iam_user_policy" "backups" {
  name = "add-backups"
  user = aws_iam_user.backups.name
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = ["s3:PutObject"]
      Resource = "${aws_s3_bucket.backups.arn}/*"
    }]
  })
}

resource "aws_iam_access_key" "backups" {
  user = aws_iam_user.backups.name
}

output "storage" {
  description = "Bucket names and the access key ids (secrets: documents_secret_key, backups_secret_key)."
  value = {
    region           = var.region
    documents_bucket = aws_s3_bucket.documents.bucket
    documents_key_id = aws_iam_access_key.documents.id
    backups_bucket   = aws_s3_bucket.backups.bucket
    backups_key_id   = aws_iam_access_key.backups.id
  }
}

output "documents_secret_key" {
  value     = aws_iam_access_key.documents.secret
  sensitive = true
}

output "backups_secret_key" {
  value     = aws_iam_access_key.backups.secret
  sensitive = true
}
