package com.bank.digital_bank.transaction;

import com.bank.digital_bank.account.Account;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 交易流水，对应数据库 t_transaction。
 * 一笔转账会生成两条流水：转出方 TRANSFER_OUT、转入方 TRANSFER_IN。
 */
@Getter
@Setter
@Entity
@Table(name = "t_transaction",
        indexes = @Index(name = "idx_transaction_account_time", columnList = "account_id, create_time"))
public class Transaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private Account account;

    /** DEPOSIT / WITHDRAW / TRANSFER_IN / TRANSFER_OUT */
    @Column(nullable = false, length = 20)
    private String type;

    @Column(nullable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    /** 备注，例如“存款”“转账给 6222...” */
    @Column(length = 255)
    private String remark;

    @Column(name = "create_time", nullable = false, updatable = false)
    private LocalDateTime createTime;

    @PrePersist
    public void prePersist() {
        if (createTime == null) {
            createTime = LocalDateTime.now();
        }
    }
}
