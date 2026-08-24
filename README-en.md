<div align="center">

# BareZen-SaaS

<img src="assets/brand/logo-wide.png" alt="BareZen-SaaS" width="100%"/>

[![CI](https://github.com/linanwanttodo/BareZen-SaaS/actions/workflows/ci.yml/badge.svg)](https://github.com/linanwanttodo/BareZen-SaaS/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Java](https://img.shields.io/badge/Java-21-orange.svg)](https://github.com/linanwanttodo/BareZen-SaaS/blob/master/pom.xml)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.0.x-6DB33F.svg)](https://spring.io/projects/spring-boot)
[![Vue](https://img.shields.io/badge/Vue-3-42B883.svg)](https://vuejs.org/)

</div>


-------

BareZen-SaaS is a multi-tenant platform for subscription infrastructure: products and
plans, prices, customers, checkout sessions, subscription lifecycle, payments, invoices,
usage metering and aggregation, entitlements and quotas, webhook events and notifications.

The design is minimal, modular and composable. Each business domain is an independent
service; services collaborate only through HTTP and event contracts, and each service owns
its database. No service reads another service's tables.

## Status

The business scope is complete: gateway, 10 services, four frontend apps, local
infrastructure and an observability baseline. Identity covers users, roles, password login,
access and refresh tokens. Tenant covers tenants, members and developer applications.
Catalog covers products, plans and prices. Subscription covers customers, checkout sessions,
lifecycle and hosted checkout orchestration. Payment covers intents, confirmation and refunds
with Stripe, Alipay and WeChat adapters. Billing covers drafts, lines, finalize, payment
registration and automatic subscription invoicing. Usage covers meters, events and range
aggregation. Entitlement covers features, plan binding, grants and consumption. Webhook
covers endpoints, signed delivery, retries and event consumption. Notification covers
templates, messages, logs and SMTP delivery.

The admin console covers tenants, catalog, subscriptions, payments, billing, usage,
entitlements, webhooks, notifications, users and developer applications. The developer
portal supports login, tenant selection and application management. Every page calls real
APIs and never fakes completion with mock data.

## Tech stack

| Layer | Technology |
|---|---|
| Language | Java 21, TypeScript, SQL |
| Build | Maven (wrapper pinned 3.9.12), pnpm |
| Framework | Spring Boot 4.0.x, Spring Cloud 2025.1.x, Spring Cloud Alibaba 2025.1.x |
| Service registry | Nacos 3.1.x |
| Gateway | Spring Cloud Gateway |
| Data | PostgreSQL 16, Flyway |
| Messaging | RabbitMQ 4.x |
| Observability | Micrometer, Prometheus, Grafana, structured logs |
| Frontend | Vue 3, Vue Router, Vite, TypeScript, VitePress, Scalar |

Exact versions and compatibility notes live in [docs/TECH_STACK.md](docs/TECH_STACK.md).
UI styling is driven by shared design tokens, without extra component libraries.

## Architecture

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the service map, data ownership,
transactional outbox and event flows.

## Quick start

    cp infrastructure/.env.example infrastructure/.env
    # edit the required passwords and secrets in .env
    bash scripts/up.sh

Then open:

- Admin console: http://127.0.0.1:5130
- Developer portal: http://127.0.0.1:5131
- Hosted checkout: http://127.0.0.1:5132
- API gateway: http://127.0.0.1:8080
- Docs site: http://127.0.0.1:5176

Development seed users exist in each service's `db/seed` directory; production profiles do
not load them. Credentials for the local admin account are documented in the Chinese README.

Sign in through the gateway: `POST /platform-api/v1/auth/login`.

## Testing

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw verify

    cd frontend
    pnpm install --frozen-lockfile
    pnpm build
    pnpm test
    pnpm test:e2e

CI runs the backend, frontend and secret scans on every push and pull request.

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [API contracts](docs/API.md)
- [Domain events](docs/EVENTS.md)
- [Database](docs/DATABASE.md)
- [Security](docs/SECURITY.md)
- [Deployment](docs/DEPLOYMENT.md)
- [Tech stack](docs/TECH_STACK.md)
- [Contributing](CONTRIBUTING.md)
- [Changelog](CHANGELOG.md)
- [Build log](tutorial-docs/README.md)

## License

Released under the [MIT License](LICENSE). Other languages: 简体中文 [README](README.md).
