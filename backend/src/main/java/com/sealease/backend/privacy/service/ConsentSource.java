package com.sealease.backend.privacy.service;

/** Where a person agreed to the privacy notice. */
public enum ConsentSource {
	SIGN_UP,
	INVITATION,
	/** Asked after signing in: accounts from before the notice, or from before its latest version. */
	SIGNED_IN
}
