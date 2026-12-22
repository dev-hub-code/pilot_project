import type { DocumentPurpose, KycSubmission, Profile } from "@/types/user";
import { humanize } from "@/utils/format";

export const KYC_DOCUMENT_LABEL: Record<DocumentPurpose, string> = {
  KYC_AADHAAR_CARD: "Aadhaar card",
  KYC_PAN_CARD: "PAN card",
  KYC_SIGNATURE: "Signature",
  KYC_AADHAAR_FRONT: "Aadhaar card, front",
  KYC_AADHAAR_BACK: "Aadhaar card, back",
  KYC_IDENTITY_FRONT: "Identity document, front",
  KYC_IDENTITY_BACK: "Identity document, back",
  KYC_SELFIE: "Selfie",
  KYC_PROOF_OF_ADDRESS: "Proof of address",
};

/** A card sent as two images, named once with its sides: "Aadhaar card (front and back)". */
const TWO_SIDED: { name: string; front: DocumentPurpose; back: DocumentPurpose }[] = [
  { name: "Aadhaar card", front: "KYC_AADHAAR_FRONT", back: "KYC_AADHAAR_BACK" },
  { name: "Identity document", front: "KYC_IDENTITY_FRONT", back: "KYC_IDENTITY_BACK" },
];

/**
 * The documents of a submission in one line for the investor, Aadhaar first and each card once:
 * "Aadhaar card (front and back), PAN card, Signature".
 */
export function submittedDocuments(purposes: DocumentPurpose[]): string {
  const sent = new Set(purposes);
  const parts: string[] = [];
  for (const { name, front, back } of TWO_SIDED) {
    const sides = [sent.has(front) && "front", sent.has(back) && "back"].filter(Boolean).join(" and ");
    if (sides) parts.push(`${name} (${sides})`);
    sent.delete(front);
    sent.delete(back);
  }
  const order: DocumentPurpose[] = ["KYC_AADHAAR_CARD", "KYC_PAN_CARD", "KYC_SIGNATURE", "KYC_SELFIE", "KYC_PROOF_OF_ADDRESS"];
  for (const purpose of order) if (sent.delete(purpose)) parts.push(KYC_DOCUMENT_LABEL[purpose]);
  for (const purpose of sent) parts.push(KYC_DOCUMENT_LABEL[purpose]);
  return parts.join(", ");
}

/**
 * Whether a draft's Aadhaar card is in: its number and both sides. A draft started when the card was one image still
 * needs the two sides.
 */
export function hasAadhaarCard(s: Pick<KycSubmission, "aadhaarNumber" | "documents"> | null | undefined): boolean {
  const has = new Set(s?.documents.map((d) => d.purpose));
  return Boolean(s?.aadhaarNumber) && has.has("KYC_AADHAAR_FRONT") && has.has("KYC_AADHAAR_BACK");
}

/** Personal details still to fill in before identity verification; mirrors the backend's check. */
export function missingPersonalDetails(profile: Profile): string[] {
  const blank = (value: string | null | undefined) => !value || !value.trim();
  const a = profile.address;
  return [
    blank(profile.phone) && "mobile phone",
    !profile.dateOfBirth && "date of birth",
    blank(profile.nationality) && "nationality",
    (!a || blank(a.line1) || blank(a.city) || blank(a.stateRegion) || blank(a.postalCode) || blank(a.country)) && "address",
  ].filter((item): item is string => Boolean(item));
}

/** "234567890124" -> "2345 6789 0124", as printed on the card. */
export function formatAadhaar(digits: string | null): string {
  return digits ? digits.replace(/(\d{4})(?=\d)/g, "$1 ") : "—";
}

/** The submitted identity numbers in full: "Aadhaar 2345 6789 0124 · PAN ABCDE1234F" (or an older single document). */
export function kycNumbers(s: KycSubmission): string {
  if (s.aadhaarNumber || s.panNumber) {
    return [s.aadhaarNumber && `Aadhaar ${formatAadhaar(s.aadhaarNumber)}`, s.panNumber && `PAN ${s.panNumber}`]
      .filter(Boolean).join(" · ");
  }
  return s.documentType ? `${humanize(s.documentType)} ${s.documentNumber ?? ""}`.trim() : "—";
}
