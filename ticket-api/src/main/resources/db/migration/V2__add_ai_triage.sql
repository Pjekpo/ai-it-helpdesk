-- Records who triaged a ticket (a person or the AI) and which knowledge base articles the AI used.
-- Both columns are empty for tickets that have not been triaged.
-- One column per statement, so the same script runs on Azure SQL and on H2.

ALTER TABLE tickets ADD triage_source VARCHAR(10) NULL;
ALTER TABLE tickets ADD kb_articles NVARCHAR(500) NULL;
