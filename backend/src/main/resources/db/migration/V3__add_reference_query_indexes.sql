-- 期間検索・時刻順検索を支援する。既存データと価格の精度は変更しない。
CREATE INDEX idx_market_snapshots_observed_id ON market_snapshots (observed_at, id);

-- 市場条件による親行の絞込みと、収集履歴の新しい順の取得を支援する。
CREATE INDEX idx_collection_runs_market ON collection_runs (exchange, symbol, id);
CREATE INDEX idx_collection_runs_started_id ON collection_runs (started_at, id);
