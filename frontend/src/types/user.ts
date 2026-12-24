/** Mirrors of the backend's Phase 3 DTOs (user, kyc and bankaccount modules). */
import type { BranchRef } from "./branch";

export type UserStatus = "ACTIVE" | "SUSPENDED" | "DISABLED";
export type KycStatus = "NOT_SUBMITTED" | "PENDING" | "APPROVED" | "REJECTED";

export interface Address {
  line1: string | null;
  line2: string | null;
  city: string | null;
  stateRegion: string | null;
  postalCode: string | null;
  country: string | null;
}

export interface Profile {
  id: string;
  /** The readable ID ("SL03500"). */
  userCode: string;
  email: string;
  firstName: string;
  lastName: string;
  status: UserStatus;
  /** In international form, e.g. "+919876543210". */
  phone: string | null;
  /** The phone number's country (ISO 3166-1 alpha-2); null for a number saved before countries were asked. */
  phoneCountry: string | null;
  dateOfBirth: string | null;
  nationality: string | null;
  address: Address;
  taxResidencyCountry: string | null;
  taxIdMasked: string | null;
  kycStatus: KycStatus;
  emailNotifications: boolean;
  smsNotifications: boolean;
  /** Signs in with a code from an authenticator app (required of staff). */
  twoFactorEnabled: boolean;
}

export type IdentityDocumentType = "PASSPORT" | "NATIONAL_ID" | "DRIVING_LICENSE";
/** DRAFT until the Aadhaar, the PAN and the signature are all uploaded; PENDING (under review) once they are. */
export type KycSubmissionStatus = "DRAFT" | "PENDING" | "APPROVED" | "REJECTED";
export type DocumentPurpose =
  | "KYC_AADHAAR_FRONT" | "KYC_AADHAAR_BACK" | "KYC_PAN_CARD" | "KYC_SIGNATURE"
  // Earlier submissions: Aadhaar as one image with both sides, or one identity document with selfie and proof of address.
  | "KYC_AADHAAR_CARD"
  | "KYC_IDENTITY_FRONT" | "KYC_IDENTITY_BACK" | "KYC_SELFIE" | "KYC_PROOF_OF_ADDRESS";

/** The reviewer a KYC review or bank-account verification is assigned to; only they may decide it. */
export interface Assignee {
  id: string;
  name: string;
  assignedAt: string;
}

export interface KycSubmission {
  id: string;
  userId: string;
  status: KycSubmissionStatus;
  legalFirstName: string;
  legalLastName: string;
  dateOfBirth: string;
  nationality: string;
  /** The full 12 digits; null on submissions made before Aadhaar and PAN. */
  aadhaarNumber: string | null;
  /** e.g. "ABCDE1234F". */
  panNumber: string | null;
  /** Submissions made before Aadhaar and PAN carried one identity document instead. */
  documentType: IdentityDocumentType | null;
  documentNumber: string | null;
  documentIssuingCountry: string | null;
  documentExpiryDate: string | null;
  submittedAt: string;
  reviewedAt: string | null;
  reviewedBy: string | null;
  rejectionReason: string | null;
  /** Null in the investor's own view, and while nobody has taken the review. */
  assignee: Assignee | null;
  documents: { id: string; purpose: DocumentPurpose }[];
}

export interface UserAccount {
  id: string;
  email: string;
  firstName: string;
  lastName: string;
  status: UserStatus;
}

export interface KycReviewDetail {
  submission: KycSubmission;
  account: UserAccount;
  /** The investor's address as their profile holds it now; null when they have none. */
  address: Profile["address"] | null;
}

export type BankAccountStatus = "PENDING_VERIFICATION" | "VERIFIED" | "REJECTED" | "REMOVED";

export type BankProofType = "BANK_STATEMENT" | "CANCELLED_CHEQUE" | "PASSBOOK";

export interface BankAccount {
  id: string;
  accountHolderName: string;
  /** From the IFSC directory; missing when it did not know the code or could not be reached. */
  bankName: string | null;
  country: string;
  currency: string;
  /** The full account number, unmasked. */
  accountNumber: string;
  ifsc: string;
  accountNumberMasked: string;
  status: BankAccountStatus;
  primary: boolean;
  rejectionReason: string | null;
  createdAt: string;
  verifiedAt: string | null;
  /** Set when this account was submitted as a change of another account. */
  replacesAccountId: string | null;
  /** The proof uploaded with it; null for accounts added before proof was required. */
  proofType: BankProofType | null;
}

export interface AdminBankAccount {
  userId: string;
  account: BankAccount;
  reviewedBy: string | null;
  otherUsersWithSameAccount: number;
  /** The account a change request would retire once verified. */
  replaces: BankAccount | null;
  assignee: Assignee | null;
  /** The account's IFSC, for the reviewer to check against the proof. */
  ifsc: { code: string };
  /** The full account number, while the account awaits verification; absent otherwise. */
  accountNumber?: string | null;
  /** The full number of the account it replaces, on the same terms. */
  replacesAccountNumber?: string | null;
}

export interface AdminUserSummary {
  id: string;
  /** Investor (a role grants the investor portal) or employee. */
  kind: "INVESTOR" | "EMPLOYEE";
  /** The readable ID ("SL03500"). */
  userCode: string;
  email: string;
  firstName: string;
  lastName: string;
  status: UserStatus;
  kycStatus: KycStatus;
  /** When the user confirmed their email address; null while it is unverified. */
  emailVerifiedAt: string | null;
  createdAt: string;
  lastLoginAt: string | null;
  /** Network (made by an administrator) or online (self-registered); null for employees. */
  investorType: "NETWORK" | "ONLINE" | null;
  /** The network investor's branch; null for everyone else, or when they have none yet. */
  branch: BranchRef | null;
}

export interface AdminUserDetail {
  summary: AdminUserSummary;
  profile: Profile;
  statusReason: string | null;
  statusChangedAt: string | null;
}

/** The bank an IFSC code belongs to; `bank` is set when the status is FOUND. */
export interface IfscLookup {
  status: "FOUND" | "NOT_FOUND" | "UNAVAILABLE";
  bank: string | null;
}
