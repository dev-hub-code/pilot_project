/** Mirrors of the backend's privacy DTOs. */
import type { KycStatus } from "./user";

export type PrivacyRequestType = "CORRECTION" | "DELETION" | "CONSENT_WITHDRAWAL" | "COMPLAINT";
export type PrivacyRequestStatus = "OPEN" | "COMPLETED" | "DECLINED" | "CANCELLED";

export type RequestChannel = "EMAIL" | "PHONE" | "LETTER" | "IN_PERSON";

export interface Correction {
  firstName: string | null;
  lastName: string | null;
  dateOfBirth: string | null;
  nationality: string | null;
}

export interface PrivacyRequest {
  id: string;
  type: PrivacyRequestType;
  status: PrivacyRequestStatus;
  details: string | null;
  /** The right values; null for other requests, and once a correction is closed. */
  correction: Correction | null;
  createdAt: string;
  dueAt: string;
  closedAt: string | null;
  response: string | null;
  /** How it reached us, when staff recorded it; null if made in the app. */
  channel: RequestChannel | null;
}

export interface Nominee {
  name: string;
  relationship: string;
  phone: string | null;
  email: string | null;
}

export interface PrivacyConsentStatus {
  version: number | null;
  agreed: boolean;
  agreedAt: string | null;
  /** Set only while consent is withdrawn. */
  withdrawnAt: string | null;
}

export interface PrivacyOverview {
  consent: PrivacyConsentStatus;
  requests: PrivacyRequest[];
  nominee: Nominee | null;
}

export interface AdminPrivacyRequest {
  request: PrivacyRequest;
  userId: string;
  email: string;
  current: Correction & { kycStatus: KycStatus | null };
  ties: { runningInvestments: number; withdrawalsInProgress: number; walletHasMoney: boolean };
  closedByName: string | null;
  /** Set only when staff recorded it for the person. */
  recorded: { byName: string; identityCheck: string | null } | null;
}

/** How long personal data is kept ("8 years"; null: never deleted), and how much is past that now. */
export interface RetentionStatus {
  enabled: boolean;
  enquiries: string | null;
  support: string | null;
  account: string | null;
  records: string | null;
  due: { enquiries: number; supportRequests: number; profiles: number; records: number };
}

export type BreachAudience = "EVERYONE" | "ACCOUNTS" | "CHOSEN";

export interface BreachNotice {
  title: string;
  discoveredAt: string;
  whatHappened: string;
  consequences: string;
  ourMeasures: string;
  yourSteps: string;
  contact: string;
  audience: BreachAudience;
  chosenEmails: string | null;
}

export interface BreachView {
  id: string;
  notice: BreachNotice;
  /** When the detailed report to the Data Protection Board is due. */
  boardDueAt: string;
  recipients: number;
  sent: number;
  failed: number;
  createdAt: string;
  createdByName: string;
  /** Null for a draft. */
  sentAt: string | null;
  sentByName: string | null;
}

/** Where the deletion of an account stands; all null when nobody asked for it. */
export interface AccountDeletion {
  requestedAt: string | null;
  requestDueAt: string | null;
  /** When it was approved and the account closed. */
  closedAt: string | null;
  profileErasedAfter: string | null;
  recordsErasedAfter: string | null;
  profileErasedAt: string | null;
  recordsErasedAt: string | null;
}
