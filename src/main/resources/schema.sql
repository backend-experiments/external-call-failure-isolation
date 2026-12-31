DROP TABLE IF EXISTS container;
CREATE TABLE container (
    seq BIGINT AUTO_INCREMENT PRIMARY KEY,
    request_id CHAR(36) NOT NULL UNIQUE, -- 없으면 갱신이 다른 요청의 행까지 잠근다
    status VARCHAR(10) NOT NULL,
    external_id VARCHAR(40) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    KEY idx_container_status (status, seq)
);
