-- V22: leituras da caixa de candidaturas (ESP32 + HC-SR04) recebidas por MQTT
CREATE TABLE core.box_reading (
    box_reading_id bigserial PRIMARY KEY,
    device varchar(40) NOT NULL,
    distance_cm numeric(6, 1) NOT NULL,
    fill_pct numeric(4, 1) NOT NULL,
    received_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT box_reading_distance_check CHECK (distance_cm BETWEEN 0 AND 500),
    CONSTRAINT box_reading_fill_check CHECK (fill_pct BETWEEN 0 AND 100)
);

CREATE INDEX idx_box_reading_received_at ON core.box_reading (received_at DESC);
