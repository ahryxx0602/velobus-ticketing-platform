package com.ticket.batch.reconciliation;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class VnpayStatementRow {
    private String vnpTxnRef;
    private String vnpTransactionNo;
    private Long vnpAmount; // Đơn vị VNPay gốc (VND * 100)
    private String vnpResponseCode;
    private String vnpPayDate;
}
