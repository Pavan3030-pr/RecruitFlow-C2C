ALTER TABLE gmail_test_attempts ADD COLUMN followup_state VARCHAR(24) CHECK(followup_state IN ('CLAIMED','PROVIDER_ACCEPTED','UNKNOWN'));
ALTER TABLE gmail_test_attempts ADD COLUMN followup_message_id VARCHAR(128);
ALTER TABLE gmail_test_attempts ADD COLUMN opted_out BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE gmail_test_attempts ADD CONSTRAINT gmail_test_followup_message_check CHECK (((followup_state='PROVIDER_ACCEPTED') IS TRUE) = (followup_message_id IS NOT NULL));
