import type { StatusTone } from "@/components/ui/status-badge";
import { COUNTRY_OPTIONS } from "@/lib/countries";
import type { Correction, PrivacyRequestStatus, PrivacyRequestType, RequestChannel } from "@/types/privacy";
import { formatDayMonthYear } from "@/utils/format";

export const REQUEST_LABEL: Record<PrivacyRequestType, string> = {
  CORRECTION: "Correct my details",
  DELETION: "Delete my data",
  CONSENT_WITHDRAWAL: "Consent withdrawn",
  COMPLAINT: "Privacy complaint",
};

export const REQUEST_STATUS: Record<PrivacyRequestStatus, { label: string; tone: StatusTone }> = {
  OPEN: { label: "Open", tone: "warning" },
  COMPLETED: { label: "Done", tone: "success" },
  DECLINED: { label: "Declined", tone: "danger" },
  CANCELLED: { label: "Cancelled", tone: "neutral" },
};

/** The details a correction covers, as label and readable value. */
export function correctionRows(values: Correction): { key: keyof Correction; label: string; value: string | null }[] {
  return [
    { key: "firstName", label: "First name", value: values.firstName },
    { key: "lastName", label: "Last name", value: values.lastName },
    { key: "dateOfBirth", label: "Date of birth", value: formatDayMonthYear(values.dateOfBirth) || null },
    { key: "nationality", label: "Nationality",
      value: COUNTRY_OPTIONS.find((c) => c.value === values.nationality)?.label ?? values.nationality },
  ];
}

export const CHANNEL_LABEL: Record<RequestChannel, string> = { EMAIL: "email", PHONE: "phone", LETTER: "letter", IN_PERSON: "in person" };
