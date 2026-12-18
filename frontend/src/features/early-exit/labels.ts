import type { StatusTone } from "@/components/ui/status-badge";
import type { EarlyExitStatus } from "@/types/early-exit";

export const EARLY_EXIT_STATUS_LABEL: Record<EarlyExitStatus, string> = {
  REQUESTED: "Early exit requested",
  OFFERED: "Settlement offered",
  ACCEPTED: "Exited",
  DECLINED: "Declined",
  REJECTED: "Turned down",
};

export const EARLY_EXIT_TONE: Record<EarlyExitStatus, StatusTone> = {
  REQUESTED: "warning",
  OFFERED: "warning",
  ACCEPTED: "neutral",
  DECLINED: "neutral",
  REJECTED: "danger",
};
