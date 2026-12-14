-- Staff block accounts by suspending them; "disabling" was the same thing under another name and is gone.
UPDATE permissions SET description = 'Reopen closed accounts, cancelling their scheduled deletion; suspensions by its holders can only be undone by holders' WHERE code = 'USER_DISABLE';
