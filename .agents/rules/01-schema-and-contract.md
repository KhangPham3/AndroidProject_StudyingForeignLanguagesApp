# Schema & Contract-First Rules

1. **Single Source of Truth:** `database/init_database.sql` defines all 8 core PostgreSQL tables and 3 enum types (`user_role`, `skill_type`, `submission_status`) plus `ReviewRating` (`1..4`).
2. **Simultaneous Sync:** Any schema or API change MUST be synchronized across:
   - `database/init_database.sql`
   - `backend-server/app/models/` (SQLAlchemy 2.0 ORM)
   - `backend-server/app/schemas/` (Pydantic v2 DTOs)
   - `android-client/app/src/main/java/com/dnc/ailang/` (Room Entities & Retrofit DTOs)
3. **100% Open-Source / 0 VND Constraint:** Never propose or integrate paid external APIs (OpenAI, Google Cloud Speech, Azure Speech, SQL Server).
4. **No Hardcoded Secrets:** Never hardcode passwords, JWT secrets, or Firebase credentials in source code; read from `.env` or `local.properties`.
