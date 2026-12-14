package com.sealease.backend.privacy.breach;

/** Whose data the breach affects. */
public enum BreachAudience {
	/** Every account, and everyone who sent an enquiry or was invited. */
	EVERYONE,
	/** Every account, investors and employees, open or closed. */
	ACCOUNTS,
	/** The people whose email addresses are listed. */
	CHOSEN
}
