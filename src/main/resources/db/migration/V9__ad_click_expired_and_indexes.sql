ALTER TABLE ad_click DROP CONSTRAINT ck_ad_click_status;
ALTER TABLE ad_click ADD CONSTRAINT ck_ad_click_status
    CHECK (status IN ('CHARGED', 'UNCHARGED_NO_FUNDS', 'UNCHARGED_BUDGET', 'DUPLICATE', 'EXPIRED'));
CREATE INDEX ix_ad_impression_product ON ad_impression (product_id);
CREATE INDEX ix_ad_impression_bid ON ad_impression (bid_id);
CREATE INDEX ix_ad_click_clicked_at ON ad_click (clicked_at);
