package com.sealease.backend.earlyexit.entity;

import java.util.EnumSet;
import java.util.Set;

/**
 * REQUESTED (the investment's returns are held back) → OFFERED (finance set a settlement amount; it may set it again)
 * → ACCEPTED (the investment ended, the settlement is withdrawn) or DECLINED (the investor said no, or withdrew the
 * request). Staff may turn a request down (REJECTED) until the investor accepts. Only ACCEPTED ends the investment;
 * after DECLINED or REJECTED it carries on and the held-back returns are credited.
 */
public enum EarlyExitStatus {
	REQUESTED,
	OFFERED,
	ACCEPTED,
	DECLINED,
	REJECTED;

	/** Still being decided: the investment's returns, and the commission on them, are held back. */
	public static final Set<EarlyExitStatus> OPEN = EnumSet.of(REQUESTED, OFFERED);

	public boolean isOpen() {
		return OPEN.contains(this);
	}
}
