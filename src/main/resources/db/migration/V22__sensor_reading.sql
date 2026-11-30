-- V22: leituras do sensor IoT (ESP32) recebidas por MQTT
CREATE TABLE core.sensor_reading (
    sensor_reading_id bigserial PRIMARY KEY,
    device varchar(100) NOT NULL,
    temperature numeric(5, 2) NOT NULL,
    humidity numeric(5, 2) NOT NULL,
    received_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX idx_sensor_reading_received_at ON core.sensor_reading (received_at DESC);
