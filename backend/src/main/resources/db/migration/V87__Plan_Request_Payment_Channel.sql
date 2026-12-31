-- V87__Plan_Request_Payment_Channel.sql
-- How the store chose to pay each plan request: ONLINE (checkout) or SUPPORT (the team contacts it). The requests that
-- already exist were all sent to the team. No CHECK: the application validates the values (H2 2.4.x bug).
ALTER TABLE plan_requests ADD COLUMN payment_channel VARCHAR(10) DEFAULT 'SUPPORT' NOT NULL;
