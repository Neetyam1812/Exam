# Hosting Deployment Guide (Spring Boot + PostgreSQL)

The app is now configured for container deployment on **Render**, **Railway**, **Fly.io**, or any Docker-capable Java host while keeping local Windows development (`.\mvnw.cmd spring-boot:run`) unchanged.

## Environment Variables

| Variable | Default (local) | Production / Container |
| --- | --- | --- |
| `PORT` | `8081` | Set automatically by the host |
| `DATABASE_URL` | *(unset)* | Accepts `postgres://...` or `postgresql://...` (auto-converted to JDBC by `docker-entrypoint.sh`) |
| `DB_URL` | `jdbc:postgresql://localhost:5432/exam_db` | Overrides `DATABASE_URL` if set explicitly |
| `DB_USERNAME` | `postgres` | Extracted from `DATABASE_URL` or set explicitly |
| `DB_PASSWORD` | `1812` | Extracted from `DATABASE_URL` or set explicitly |
| `UPLOAD_DIR` | `C:/uploads/` | `/app/uploads` (mount a persistent disk/volume here to keep uploads across redeploys) |
| `THYMELEAF_CACHE` | `false` | `true` |
| `JPA_SHOW_SQL` | `true` | `false` |
| `JPA_DDL_AUTO` | `update` | `update` |
| `TAB_TERMINATION` | `false` | `true` to terminate exams on tab switch |

> **Note:** Free ephemeral filesystems wipe `/app/uploads` on every redeploy/restart. Mount a persistent volume at `/app/uploads` (or move uploads to object storage) if uploaded question papers must persist across deployments.

---

## Option A: Render (Blueprint)

1. Push the `exam/` folder as the root of a GitHub/GitLab repository (if pushing the outer folder `Examdb17/`, move `render.yaml` to the repo root and set `rootDir: exam`).
2. In Render Dashboard → **New** → **Blueprint**, select the repository.
3. Render reads `render.yaml`, creates the `exam-db` PostgreSQL database and `exam-portal` Docker web service, wires `DATABASE_URL`, and deploys.
   - Note: Render's **free** PostgreSQL database expires after 30 days. For long-term free hosting, connect an external Postgres database (such as Neon) by setting `DATABASE_URL` manually.

## Option B: Railway

1. Create a new Railway project and deploy from your repo (set Root Directory to `exam` if needed — Railway detects `Dockerfile` automatically).
2. Add a **PostgreSQL** service in the same project.
3. On the web service, add a variable `DATABASE_URL` referencing `${{Postgres.DATABASE_URL}}` (and optionally attach a Volume mounted at `/app/uploads`).
4. Generate a public domain under **Settings → Networking**.

## Option C: Fly.io

1. Install `flyctl` and sign in (`fly auth login`).
2. From `exam/`:
   ```bash
   fly launch --no-deploy
   fly postgres create
   fly postgres attach <postgres-app-name>
   fly volumes create exam_uploads --size 1
   fly deploy
   ```
   Then add the volume mount in `fly.toml`:
   ```toml
   [[mounts]]
     source = "exam_uploads"
     destination = "/app/uploads"
   ```
