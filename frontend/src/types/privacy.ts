/** Mirrors of the backend's privacy DTOs. */
import type { KycStatus } from "./user";

export type PrivacyRequestType = "CORRECTION" | "DELETION" | "CONSENT_WITHDRAWAL" | "COMPLAINT";
export type PrivacyRequestStatus = "OPEN" | "COMPLETED" | "DECLINED" | "CANCELLED";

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
}
