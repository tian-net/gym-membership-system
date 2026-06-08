# Gym Membership System

Sistema de microservicios para gestion de membresias de gimnasio con monitoreo en Kubernetes usando Prometheus y Grafana.

## Arquitectura

```
┌─────────────────────────────────────────────────────────┐
│                    MINIKUBE CLUSTER                     │
│                   namespace: gym-system                 │
│                                                         │
│  ┌─────────────────┐   HTTP    ┌─────────────────────┐  │
│  │  gym-members-api │ ────────► │   gym-plans-api     │  │
│  │  Spring Boot     │           │   Spring Boot        │  │
│  │  Puerto: 8081    │           │   Puerto: 8080       │  │
│  └────────┬────────┘           └──────────┬──────────┘  │
│           │ /metrics                      │ /metrics     │
│           └──────────────┬────────────────┘              │
│                          ▼                               │
│              ┌──────────────────────┐                    │
│              │     PROMETHEUS       │                    │
│              │  (scrape cada 15s)   │                    │
│              └──────────┬───────────┘                    │
│                         │                                │
│              ┌──────────▼──────────┐                    │
│              │      GRAFANA        │                    │
│              │  Dashboards + Alertas│                    │
│              └─────────────────────┘                    │
└─────────────────────────────────────────────────────────┘
```

## Estructura del proyecto

```
gym-membership-system/
├── microservices/
│   ├── gym-plans-api/          # Catalogo de planes
│   │   ├── pom.xml
│   │   ├── Dockerfile
│   │   └── src/main/java/com/gym/plans/
│   │       ├── GymPlansApplication.java
│   │       ├── controller/PlanController.java
│   │       ├── model/Plan.java
│   │       └── service/PlanService.java
│   └── gym-members-api/        # Registro de miembros
│       ├── pom.xml
│       ├── Dockerfile
│       └── src/main/java/com/gym/members/
│           ├── GymMembersApplication.java
│           ├── controller/MemberController.java
│           ├── model/Member.java
│           ├── service/MemberService.java
│           └── service/PlanClient.java
├── k8s/
│   ├── namespace.yaml
│   ├── deployments.yaml
│   ├── services.yaml
│   ├── service-monitors.yaml
│   └── prometheus-rule.yaml
├── scripts/
│   ├── setup.sh
│   └── teardown.sh
├── load-testing/
│   └── stress.sh
├── grafana/
│   └── dashboard.json
├── docs/
│   └── informe.md
└── README.md
```

## Prerequisitos

- Docker Desktop
- Minikube
- kubectl
- Helm
- Java 17
- Maven

## Instalacion

```bash
git clone <tu-repo>
cd gym-membership-system
bash scripts/setup.sh
```

## URLs de acceso

| Servicio | URL |
|----------|-----|
| Gym Plans API | http://localhost:30080 |
| Gym Members API | http://localhost:30081 |
| Prometheus | http://localhost:30200 |
| Grafana | http://localhost:30300 |

Credenciales Grafana: admin / gymadmin123

## Endpoints

### gym-plans-api (puerto 8080)
- `GET /api/health` — Health check
- `GET /api/plans` — Listar planes
- `GET /api/plans/{id}` — Obtener plan
- `POST /api/plans` — Crear plan
- `PUT /api/plans/{id}` — Actualizar plan
- `/metrics` — Metricas Prometheus

### gym-members-api (puerto 8081)
- `GET /api/health` — Health check
- `GET /api/members` — Listar miembros
- `GET /api/members/{id}` — Obtener miembro
- `POST /api/members` — Registrar miembro (consulta gym-plans-api)
- `GET /api/members/plan/{planId}` — Miembros por plan
- `/metrics` — Metricas Prometheus

## Metricas expuestas

### gym-plans-api
- `gym_plans_created_total` (Counter) — Planes creados
- `gym_active_plans` (Gauge) — Planes activos
- `gym_plans_request_duration_seconds` (Timer) — Latencia de requests
- `gym_requests_total` (Counter) — Total requests
- `gym_plans_api_delay_ms` (Gauge) — Delay artificial

### gym-members-api
- `gym_members_registered_total` (Counter) — Miembros registrados
- `gym_active_members` (Gauge) — Miembros activos
- `gym_member_registration_duration_seconds` (Timer) — Duracion registro
- `gym_members_registration_errors_total` (Counter) — Errores de registro

## Alertas

| Alerta | Descripcion |
|--------|-------------|
| GymPlansApiDown | Servicio de planes caido por mas de 1 min |
| GymMembersApiDown | Servicio de miembros caido por mas de 1 min |
| AltaTasaDeErroresEnRegistro | Errores en registro de miembros |
| LatenciaAltaEnPlanes | P95 de latencia supera 1s |

## Casuisticas

### Casuistica 1 — Servicio Caido
Simular CrashLoopBackOff eliminando el health endpoint.

### Casuistica 2 — Servicio Lento
Activar delay artificial en gym-plans-api via env var.

### Casuistica 3 — Plan Desactivado
Desactivar un plan mientras un miembro intenta registrarse.

## Referencias

- **Spring Initializr** — https://start.spring.io — Para generar la estructura base del proyecto Spring Boot.
- **Documentacion oficial de Micrometer** — https://docs.micrometer.io/micrometer/reference/concepts/meters.html — Tipos de medidores (Counter, Gauge, Timer) y configuracion.
- **Repositorio kube-prometheus-stack en Helm** — https://github.com/prometheus-community/helm-charts/tree/main/charts/kube-prometheus-stack — Parametros del values.yaml para configurar Prometheus, Grafana y AlertManager.
- **Documentacion del ServiceMonitor CRD** — https://doc.crds.dev/github.com/prometheus-operator/prometheus-operator/monitoring.coreos.com/ServiceMonitor/v1 — Definicion del recurso ServiceMonitor del Prometheus Operator.
- **Cheatsheet de PromQL** — https://promql.fyi/ — Guia rapida de consultas PromQL.
