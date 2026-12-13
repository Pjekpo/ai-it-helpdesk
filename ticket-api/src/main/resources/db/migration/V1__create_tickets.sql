-- Tickets raised by staff. Written in T-SQL for Azure SQL.
-- The same script runs on H2 (SQL Server mode) for local runs and tests.

CREATE TABLE tickets (
    id                 BIGINT IDENTITY(1,1) NOT NULL,
    title              NVARCHAR(200)  NOT NULL,
    description        NVARCHAR(4000) NOT NULL,
    requester_name     NVARCHAR(120)  NOT NULL,
    requester_email    NVARCHAR(254)  NOT NULL,
    category           VARCHAR(30)    NULL,
    priority           VARCHAR(20)    NOT NULL,
    status             VARCHAR(20)    NOT NULL,
    escalation_level   VARCHAR(10)    NOT NULL,
    assigned_to        NVARCHAR(120)  NULL,
    suggested_fix      NVARCHAR(4000) NULL,
    resolution_notes   NVARCHAR(4000) NULL,
    created_at         DATETIME2      NOT NULL,
    updated_at         DATETIME2      NOT NULL,
    response_due_at    DATETIME2      NOT NULL,
    resolution_due_at  DATETIME2      NOT NULL,
    first_responded_at DATETIME2      NULL,
    resolved_at        DATETIME2      NULL,
    CONSTRAINT pk_tickets PRIMARY KEY (id)
);

-- The work queue filters by status and priority. Search results are listed newest first.
CREATE INDEX ix_tickets_status_priority ON tickets (status, priority);
CREATE INDEX ix_tickets_created_at ON tickets (created_at);
