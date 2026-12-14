package com.sealease.backend.privacy.retention;

/**
 * The retention periods in force (e.g. "8 years"; {@code null}: never deleted) and what is past them now.
 *
 * @param enabled whether the daily job deletes it
 */
public record RetentionStatus(boolean enabled, String enquiries, String support, String account, String records, Due due) {

	public record Due(int enquiries, int supportRequests, int profiles, int records) {

		public int total() {
			return enquiries + supportRequests + profiles + records;
		}
	}

}
