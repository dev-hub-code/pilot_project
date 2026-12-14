package com.sealease.backend.user.entity;

public enum UserStatus {

	/** May sign in and use the platform. */
	ACTIVE,
	/** Temporarily blocked by an administrator; nothing is deleted. */
	SUSPENDED,
	/** Closed, shown as "Closed": its owner asked for deletion (or, before V41, a super administrator disabled it). */
	DISABLED

}
