-- Beneficios tributarios que declara cada negocio (IGV reducido de las MYPE de restaurantes).
CREATE TABLE IF NOT EXISTS tax_benefits (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(50) NOT NULL,
    name VARCHAR(150) NOT NULL,
    description VARCHAR(500) NULL,
    is_active TINYINT(1) NOT NULL DEFAULT 1,
    UNIQUE KEY uq_tax_benefits_code (code)
);

CREATE TABLE IF NOT EXISTS business_tax_benefits (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    business_id BIGINT UNSIGNED NOT NULL,
    tax_benefit_id BIGINT UNSIGNED NOT NULL,
    status ENUM('PENDIENTE','VALIDADO','RECHAZADO','REVOCADO') NOT NULL DEFAULT 'PENDIENTE',
    valid_from DATE NOT NULL,
    valid_until DATE NULL,
    verified_at DATETIME(6) NULL,
    evidence_reference VARCHAR(250) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uq_btb_business_benefit_from (business_id, tax_benefit_id, valid_from),
    CONSTRAINT fk_btb_benefit FOREIGN KEY (tax_benefit_id) REFERENCES tax_benefits (id),
    CONSTRAINT fk_btb_business FOREIGN KEY (business_id) REFERENCES business (id)
);
