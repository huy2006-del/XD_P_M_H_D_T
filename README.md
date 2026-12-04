# FreshVend

FreshVend has a Maven multi-module Spring Boot microservices backend,
React/Vite frontend, PostgreSQL database, and RabbitMQ message broker.

The backend modules are Eureka discovery, Spring Cloud Gateway, identity,
inventory, and machine/cold-chain. Spring Boot, Spring Cloud, SpringDoc OpenAPI,
and JJWT versions are managed by `backend/pom.xml`.

## Chạy toàn bộ FreshVend bằng Docker

Khởi động Docker Desktop, rồi mở PowerShell trong thư mục gốc của dự án.
Docker tự build Java, Maven và frontend từ mã nguồn.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\Initialize-DockerEnv.ps1
docker compose up -d --build --wait
```

Mở [FreshVend](http://localhost:5173) hoặc [Kiosk](http://localhost:5173/kiosk-simulator).
Với dữ liệu mới, tên đăng nhập và mật khẩu ban đầu nằm trong các dòng
`FRESHVEND_ADMIN_*` và `FRESHVEND_OPERATOR_*` của `.env`. Với database cũ, tiếp tục
dùng tài khoản cũ. Các biến này chỉ tạo tài khoản khi tên đăng nhập chưa tồn tại.

API Gateway ở `http://localhost:8080`, Eureka ở `http://localhost:8761`,
RabbitMQ Management ở `http://localhost:15672` và Swagger của ba dịch vụ
ở cổng `8081`, `8082`, `8083` qua đường dẫn `/swagger-ui/index.html`.

Dùng `stop` để tắt hệ thống và `up` để mở lại sau khi khởi động Docker Desktop.

```powershell
docker compose stop
# Sau khi mở lại Docker Desktop
docker compose up -d --wait
```

Nếu đã chạy `docker compose down` hoặc vừa cập nhật mã nguồn, có thể chạy lại
`docker compose up -d --build --wait`. Giữ file `.env` và các Docker volume
để dùng lại tài khoản, database, ảnh sản phẩm và hàng đợi.
Tuỳ chọn `docker compose down -v` xóa các volume của dự án.

Kiểm tra trạng thái bằng `docker compose ps` và xem log của gateway bằng
`docker compose logs --tail=100 api-gateway`.

## Deploy Vercel và Docker

Vercel phục vụ frontend từ thư mục `frontend`. Docker Compose chạy backend
Spring, Eureka, PostgreSQL, Redis và RabbitMQ trên máy chủ luôn bật.
Frontend kết nối trực tiếp tới HTTPS của API Gateway để REST, ảnh và SockJS
dùng chung một địa chỉ. Cổng của database và các dịch vụ nội bộ chỉ bind vào
loopback trên máy chạy Docker.

Trong Vercel, dùng các môi trường có sẵn của dự án. `Development` dùng
`VITE_API_BASE_URL=http://localhost:8080` với dự án Compose mặc định.
`Preview` và `Production` dùng `VITE_API_BASE_URL` trỏ tới API Gateway HTTPS
truy cập được từ Internet. Sau khi lưu biến trên Vercel, deploy lại môi trường
tương ứng để Vite đóng gói URL mới.

1. Trên máy chạy Docker, đặt `CORS_ALLOWED_ORIGINS` trong `.env` thành URL frontend
   Vercel chính xác, có thể kèm `http://localhost:5173,http://127.0.0.1:5173` nếu cũng
   dùng frontend Docker. Dùng dấu phẩy giữa các URL. Khởi động Compose.
2. Đưa API Gateway ở `http://127.0.0.1:8080` ra một tên miền HTTPS cố định qua
   reverse proxy hỗ trợ WebSocket hoặc [Cloudflare Tunnel](https://developers.cloudflare.com/tunnel/get-started/).
3. Khi import bằng GitHub trên Vercel, chọn Root Directory `frontend`, Framework
   `Vite` và đặt biến production `VITE_API_BASE_URL` thành URL HTTPS của gateway.
   Frontend suy ra SockJS từ URL đó. Redeploy frontend sau khi đổi biến.
   Có thể dùng các lệnh dưới đây để deploy trực tiếp từ CLI.

```powershell
npx.cmd vercel link --cwd frontend --scope chitoan10a2-9881 --project freshvend-xdpmhdt
npx.cmd vercel deploy --cwd frontend --scope chitoan10a2-9881 --prod --build-env VITE_API_BASE_URL=https://api.example.com
```

Stack `freshvend` dùng các volume PostgreSQL, ảnh sản phẩm và RabbitMQ của dự án.
Với dữ liệu đã có, đặt `FRESHVEND_SEED_DATA=false` và
`FRESHVEND_AUTO_SIMULATE_TELEMETRY=false` trong `.env` để tắt seed và mô phỏng
telemetry định kỳ. Cấu hình này giữ các tài khoản đã lưu.

Để bật Cloudflare Quick Tunnel, chạy cùng dự án Compose với profile `public`.
Tunnel chuyển HTTPS về API Gateway. PostgreSQL, RabbitMQ, Redis và các dịch vụ
Java giữ các cổng nội bộ như ở cấu hình chạy cục bộ.

```powershell
docker compose --profile public up -d --build --wait
docker compose --profile public logs --tail 35 cloudflare-tunnel
```

Sau khi tunnel cấp URL mới, lưu URL đó vào đúng môi trường Vercel rồi deploy lại.
Thay `https://url-moi.trycloudflare.com` bằng URL trong log.

```powershell
$apiUrl = 'https://url-moi.trycloudflare.com'
npx.cmd vercel env add VITE_API_BASE_URL --environment 'production,preview' --value $apiUrl --force --yes --cwd frontend --scope chitoan10a2-9881
npx.cmd vercel deploy --prod --yes --cwd frontend --scope chitoan10a2-9881
```

Nếu dùng Preview, deploy thêm một lần với `vercel deploy` bỏ cờ `--prod`, rồi
gắn URL deployment mới vào `freshvend-xdpmhdt-preview.vercel.app` bằng
`vercel alias set`. Preview cần phiên đăng nhập Vercel và dùng chung dữ liệu
dự án với Production.

Để tắt toàn bộ và giữ dữ liệu, chạy `docker compose --profile public stop`.
Cloudflare Quick Tunnel cấp URL tạm thời. Khi máy Docker tắt, các chức năng
cần backend sẽ ngừng. Khi bật lại, cập nhật Vercel nếu URL đổi.

## Run the whole project (Windows PowerShell — Local Dev)

Install Java 17+, Maven, Node.js/npm, and start Docker Desktop. Open separate
PowerShell terminals at the repository root (`C:\XD_P_M_H_D_T`).

**Terminal 1 — PostgreSQL, Redis & RabbitMQ:**

Initialize the repository-root `.env` using the Compose setup above.

```powershell
docker compose up -d postgres redis rabbitmq

```

**Terminals 2–6 — backend services (start discovery first):**

Set `DB_PASSWORD` from the repository-root `.env` value for `POSTGRES_PASSWORD`
in each terminal that runs identity, inventory or machine/cold-chain directly.
Set the shared `JWT_SECRET` and `INTERNAL_GATEWAY_SECRET` from the same `.env`
where applicable. Spring processes started outside Compose read their shell environment.

```powershell
Set-Location backend
mvn -pl discovery-server spring-boot:run

```

In four more terminals, run:

```powershell
Set-Location backend
mvn -pl identity-service spring-boot:run

```

```powershell
Set-Location backend
mvn -pl inventory-service spring-boot:run

```

```powershell
Set-Location backend
mvn -pl machine-coldchain-service spring-boot:run

```

```powershell
Set-Location backend
mvn -pl api-gateway spring-boot:run

```

The API Gateway listens on `http://localhost:8080`; Eureka is at
`http://localhost:8761`.

**Another terminal — frontend:**

Install dependencies once (or again only after `package.json` / lockfile
changes). Do not run `npm ci` while the Vite development server is running:
Windows may prevent npm from replacing its native Rolldown files.

```powershell
Set-Location frontend
npm ci

```

Then start the frontend. By default it uses the real API through the gateway at
`http://localhost:8080`; make sure `identity-service` is running and registered
with Eureka before signing in. Use the accounts already stored in PostgreSQL.
To initialize accounts in a fresh database, pass the `FRESHVEND_ADMIN_*` and
`FRESHVEND_OPERATOR_*` variables from `.env` to the identity service.

```powershell
npm run dev

```

Open the Vite URL printed in the terminal (normally `http://localhost:5173`).
Directly access the Kiosk routing: http://localhost:5173/kiosk-simulator

Stop each running server with `Ctrl+C`. Stop PostgreSQL and RabbitMQ from the repository root:

```powershell
docker compose down

```

`docker compose down -v` also deletes the database data volume.

If your terminal is currently inside `frontend`, run `Set-Location ..` (or
`cd ..`) to return to the repository root. To switch straight to the backend,
run `Set-Location ..\backend`.

The frontend requires `frontend/package.json`; install its packages from that
folder with `npm ci`. For a production frontend build, run `npm run build`.

## Database & messaging configuration

The services use separate PostgreSQL databases on `localhost:5433`:
`freshvend_identity`, `freshvend_inventory`, and `freshvend_machine_db`. A new
PostgreSQL volume creates them from `database/init/01-create-service-databases.sql`.
PostgreSQL only runs init scripts for an empty data volume. If you already have
the FreshVend volume, create any missing databases manually without deleting
the volume:

```powershell
docker exec freshvend_postgres psql -U freshvend_user -d postgres -c "CREATE DATABASE freshvend_identity;"
docker exec freshvend_postgres psql -U freshvend_user -d postgres -c "CREATE DATABASE freshvend_inventory;"
docker exec freshvend_postgres psql -U freshvend_user -d postgres -c "CREATE DATABASE freshvend_machine_db;"

```

Database URLs, usernames, passwords, ports, and the Eureka URL can be overridden
with `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `SERVER_PORT`, and
`EUREKA_SERVER_URL`. The previous monolithic database is not deleted or copied
automatically; it remains available for a deliberate data migration.

The `operators` table provides the minimal operator reference (`id`, `full_name`)
used by vending machines. Populate it from your employee-management module or
insert operator records before creating machines. For local testing, you can
create an operator directly in PostgreSQL:

```sql
INSERT INTO operators (full_name) VALUES ('Nguyễn Văn Vận Hành') RETURNING id;

```

RabbitMQ runs on `localhost:5672` (Management UI at `http://localhost:15672`,
default `guest` / `guest`). When an order payment webhook is confirmed in
`inventory-service`, a dispense event is published to `dispense.command.queue`
(backed by Dead-Letter Exchange `freshvend.dlx` and `dispense.failure.dlq`) and
consumed by `machine-coldchain-service`. Real-time telemetry updates stream over
WebSocket at `/ws-freshvend/**` via the API Gateway (`ws://localhost:8080/ws-freshvend`).

## Identity & inventory API

* `POST /api/v1/auth/login` (returns JWT `token` and user info)
* `GET /api/v1/users` and `POST /api/v1/users` (`ADMIN` only)
* `GET /api/v1/audit-logs` and `POST /api/v1/audit-logs`
* `GET /api/v1/products`, `POST /api/v1/products`, `PUT /api/v1/products/{id}`, `DELETE /api/v1/products/{id}`
* `GET /api/v1/batches`, `POST /api/v1/batches`, `POST /api/v1/restock-sessions`
* `POST /api/v1/orders`, `GET /api/v1/orders`, `POST /api/v1/payments/webhook`
* Analytics & CSV export endpoints under `/api/v1/analytics/**`

## Vending machines and locations API

* `GET /api/v1/locations` and `POST /api/v1/locations`
* `GET /api/v1/machines?status=ONLINE&locationId=1`
* `GET /api/v1/machines/{id}`
* `POST /api/v1/machines` (returns `201 Created`; serial number must be unique)
* `PUT /api/v1/machines/{id}`
* `PATCH /api/v1/machines/{id}/status` with `{"status":"MAINTENANCE"}`
* `GET /api/v1/machines/{id}/slots`
* `POST /api/v1/machines/{id}/slots`
* `PUT /api/v1/slots/{slotId}` and `DELETE /api/v1/slots/{slotId}`
* `PATCH /api/v1/slots/{slotId}/status` with `{"status":"JAMMED"}`
* `GET /api/v1/machines/{id}/telemetry/latest`
* `GET /api/v1/machines/{id}/telemetry/history?limit=30`
* `POST /api/v1/simulator/machines/{id}/temp-spike?temp=13.5`
* `POST /api/v1/simulator/machines/{id}/toggle-power`

The virtual IoT simulator records readings every 10 seconds for ONLINE
machines, with temperature in the 3.5–6.5 °C range and humidity in the
80–90% range. Slot stock mirrors load/dispense operations made through the
existing slot batch inventory API.

Create a location with `name`, `address`, `city`, and optional `latitude` and
`longitude`. Machine create/update requests accept `serialNumber`, `name`,
optional `model`, `locationId`, and `operatorId`. New machines start as
`ONLINE`; machine responses include the location summary and operator name.

## Build and test

```powershell
Set-Location backend
mvn clean install

```

## Package layout

The Java base package remains `com.example.app`, now independently compiled in
each service module.

* `discovery-server` - Eureka service registry
* `api-gateway` - reactive entry point on port 8080
* `identity-service` - existing user management on port 8081
* `inventory-service` - product, batch, FIFO stock on port 8082
* `machine-coldchain-service` - locations, machines, slots, telemetry, simulator on port 8083

```

```
