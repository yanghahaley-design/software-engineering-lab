-- ============================================================
-- 数字银行核心业务模拟系统 数据库初始化脚本
-- 环境：MySQL 8.0
-- 使用：cmd /c "mysql -u root -p < backend\init.sql"
-- 说明：
--   1. 后端 application.properties 里 spring.jpa.hibernate.ddl-auto=update，
--      启动时会自动补齐缺失的表和字段；本脚本用于「从零建库」和答辩演示时的
--      表结构说明，两者字段必须保持一致（改表结构时请同步修改本文件）。
--   2. 演示账号 admin / demo 由后端启动时的 DataInitializer 写入，
--      且只在 dev、demo profile 下开启（app.seed.enabled），本脚本不插入业务数据。
-- ============================================================

CREATE DATABASE IF NOT EXISTS digital_bank
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_general_ci;

USE digital_bank;

-- 先删子表，再删主表，方便重复执行脚本
DROP TABLE IF EXISTS t_idempotency;
DROP TABLE IF EXISTS t_transaction;
DROP TABLE IF EXISTS t_account;
DROP TABLE IF EXISTS t_user;

-- 用户表
CREATE TABLE t_user (
    id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '用户ID',
    username    VARCHAR(50)  NOT NULL COMMENT '登录用户名',
    password    VARCHAR(100) NOT NULL COMMENT 'BCrypt 加密后的密码',
    real_name   VARCHAR(50)  NOT NULL COMMENT '真实姓名',
    role        VARCHAR(20)  NOT NULL DEFAULT 'USER' COMMENT '角色：USER / ADMIN',
    create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '注册时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_user_username (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '用户表';

-- 账户表
--   status：0 正常，1 冻结
--   freeze_reason / freeze_time：冻结原因与冻结时间，解冻时清空（满足“可追溯”，
--   设计文档里的三表结构在此处做了增量扩展）
CREATE TABLE t_account (
    id            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '账户ID',
    account_no    VARCHAR(32)   NOT NULL COMMENT '银行卡号',
    user_id       BIGINT        NOT NULL COMMENT '所属用户ID',
    balance       DECIMAL(18, 2) NOT NULL DEFAULT 0.00 COMMENT '余额',
    status        TINYINT       NOT NULL DEFAULT 0 COMMENT '状态：0 正常，1 冻结',
    freeze_reason VARCHAR(100)  DEFAULT NULL COMMENT '冻结原因',
    freeze_time   DATETIME      DEFAULT NULL COMMENT '冻结时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_account_no (account_no),
    KEY idx_account_user (user_id),
    CONSTRAINT fk_account_user FOREIGN KEY (user_id) REFERENCES t_user (id),
    CONSTRAINT ck_account_balance CHECK (balance >= 0)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '账户表';

-- 交易流水表
CREATE TABLE t_transaction (
    id          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '流水ID',
    account_id  BIGINT        NOT NULL COMMENT '所属账户ID',
    type        VARCHAR(20)   NOT NULL COMMENT '类型：DEPOSIT/WITHDRAW/TRANSFER_IN/TRANSFER_OUT',
    amount      DECIMAL(18, 2) NOT NULL COMMENT '交易金额',
    remark      VARCHAR(255)  DEFAULT NULL COMMENT '备注',
    create_time DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '交易时间',
    PRIMARY KEY (id),
    KEY idx_transaction_account_time (account_id, create_time),
    CONSTRAINT fk_transaction_account FOREIGN KEY (account_id) REFERENCES t_account (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '交易流水表';

-- 幂等记录表
--   资金接口（存款/取款/转账）带 requestId 时，成功后在这里记一条；
--   同一个 (用户, requestId) 再次提交直接回放上次响应，不重复入账。
--   idem_key = userId + ":" + requestId，唯一索引保证并发下只有一个请求能落库。
CREATE TABLE t_idempotency (
    id            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    idem_key      VARCHAR(128)  NOT NULL COMMENT '幂等键：用户ID:requestId',
    api           VARCHAR(32)   NOT NULL COMMENT '接口标识：deposit/withdraw/transfer',
    response_json VARCHAR(2000) DEFAULT NULL COMMENT '首次成功的响应快照，用于回放',
    create_time   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_idempotency_key (idem_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '资金接口幂等记录表';
