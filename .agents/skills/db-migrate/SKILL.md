---
name: db-migrate
description: >-
  Initialize or reset the PostgreSQL 16 database schema from database/init_database.sql
  and verify all 8 core tables and enums exist. Use when setting up or updating the database.
---

# Database Initialization & Verification

1. Verify `database/init_database.sql` matches `AGENTS.md` Section 4 (8 tables, 3 enums).
2. With Docker Compose running (`docker compose up -d postgres`):
   ```bash
   docker compose exec -T postgres psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -f /docker-entrypoint-initdb.sql/01_init_database.sql
   ```
3. Verify tables exist:
   ```bash
   docker compose exec -T postgres psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "\dt"
   ```
