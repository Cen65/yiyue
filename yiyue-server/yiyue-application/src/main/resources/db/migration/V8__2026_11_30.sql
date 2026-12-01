ALTER TABLE payment_order ADD COLUMN waitlist_id BIGINT REFERENCES waitlist_entry(id);
ALTER TABLE payment_order ADD COLUMN change_item_id BIGINT REFERENCES schedule_change_item(id);
ALTER TABLE waitlist_entry ADD COLUMN payment_order_id BIGINT REFERENCES payment_order(id);
ALTER TABLE schedule_change_item ADD COLUMN payment_order_id BIGINT REFERENCES payment_order(id);
DROP INDEX uq_waitlist_active;
CREATE UNIQUE INDEX uq_waitlist_active ON waitlist_entry(tenant_id,patient_id,slot_id) WHERE status IN ('WAITING','OFFERED','PAYMENT_PENDING');
