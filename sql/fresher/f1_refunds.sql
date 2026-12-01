-- F1. Lệnh CREATE TABLE refunds (xem đề). Chỉ tạo bảng refunds, không sửa bảng có sẵn.

CREATE TABLE refunds(
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    booking_id BIGINT NOT NULL,
    amount BiGIN NOT NULL,
    reason VARCHAR(200) NOT NULL,
    status VARCHAR(10) NOT NULL default 'PENDING',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    constraint fk_booking_id foreign key (booking_id) references booking(id),
    constraint uq_refunds_booking_id unique (booking_id),
    constraint ck_refunds_amount check (amount > 0),
    constraint ck_refunds_status check (status in ('PENDING', 'APPROVED', 'REJECTED')
);