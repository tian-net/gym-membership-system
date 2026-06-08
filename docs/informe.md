# Informe Tecnico — Sistema de Membresia de Gimnasio

## Parte A — Conceptos

### 1. ¿Que es Micrometer y por que se usa en lugar de la libreria directa de Prometheus?

Micrometer es una facade de metricas para aplicaciones Java que proporciona una API uniforme independiente del backend de monitoreo. En lugar de acoplar la aplicacion directamente a Prometheus, Micrometer permite cambiar el sistema de monitoreo (Prometheus, Datadog, Graphite, etc.) sin modificar el codigo de la aplicacion.

En mi proyecto, uso Micrometer con el registry de Prometheus:

```java
this.plansCreatedCounter = Counter.builder("gym.plans.created.total")
    .description("Total de planes creados")
    .tag("servicio", "gym-plans-api")
    .register(meterRegistry);
```

Si en el futuro quisiera enviar las mismas metricas a Datadog, solo cambiaria la dependencia en el `pom.xml` sin tocar una sola linea de codigo.

### 2. ¿Cual es la diferencia entre Counter, Gauge y Timer?

**Counter**: Solo incrementa, nunca decrece. Sirve para contar eventos acumulados.
- Ejemplo en mi codigo: `gym.plans.created.total` en `PlanController.java` — cada vez que se crea un plan, el counter incrementa.

**Gauge**: Sube y baja. Representa un valor actual.
- Ejemplo: `gym.active.plans` en `PlanController.java` — refleja en tiempo real cuantos planes estan activos.

**Timer**: Mide duracion de eventos y su frecuencia.
- Ejemplo: `gym.member.registration.duration` en `MemberController.java` — registra cuanto tarda el proceso completo de registrar un miembro, incluyendo la llamada a gym-plans-api.

### 3. ¿Que es un ServiceMonitor y como sabe el Prometheus Operator que monitorear?

Un ServiceMonitor es un CRD (Custom Resource Definition) del Prometheus Operator que indica a Prometheus que Services debe raspear y en que ruta estan las metricas.

El Prometheus Operator busca ServiceMonitors que coincidan con su `serviceMonitorSelector` configurado en el helm values:

```yaml
serviceMonitorSelector:
  matchLabels: {}
```

Cuando creo un ServiceMonitor con labels como `monitoring: enabled`, el Operator lo detecta, extrae el selector (`app: gym-plans-api`), encuentra el Service con ese label, y configura automaticamente un job de scrape en Prometheus hacia `/metrics` en el puerto `http` del Service.

### 4. ¿Cual es la diferencia entre liveness probe y readiness probe?

**Liveness probe**: Determina si el contenedor esta vivo. Si falla, Kubernetes mata el contenedor y lo reinicia. Detecta deadlocks o estados irrecuperables.

**Readiness probe**: Determina si el contenedor esta listo para recibir trafico. Si falla, Kubernetes remueve el pod del Service (no recibe requests), pero el pod sigue corriendo.

En mi `deployments.yaml`:

```yaml
livenessProbe:
  httpGet:
    path: /api/health
    port: 8080
  initialDelaySeconds: 15
  periodSeconds: 10

readinessProbe:
  httpGet:
    path: /api/health
    port: 8080
  initialDelaySeconds: 5
  periodSeconds: 5
```

El readiness probe es mas frecuente y arranca antes porque detecta si el pod esta listo para recibir trafico. El liveness tiene un delay inicial mayor porque no queremos reiniciar prematuramente mientras la app arranca.

### 5. ¿Por que es necesario apuntar Docker al daemon de Minikube antes de construir las imagenes?

Minikube corre su propio daemon de Docker dentro de la VM o contenedor donde corre el cluster. Si construimos las imagenes con el Docker del host, Minikube no puede acceder a ellas.

Al ejecutar `eval $(minikube docker-env)`, configuramos la variable de entorno `DOCKER_HOST` para que apunte al daemon de Docker dentro de Minikube. Asi, `docker build` construye la imagen directamente donde Kubernetes puede usarla.

Ademas, usamos `imagePullPolicy: Never` en los Deployments porque la imagen solo existe en el daemon interno de Minikube, no en Docker Hub ni ningun registry.

### 6. ¿Que ocurre si no configuras el selector de ServiceMonitors en el values.yaml del chart?

Por defecto, `kube-prometheus-stack` usa `serviceMonitorSelectorNilUsesHelmValues: true`, lo que significa que solo selecciona ServiceMonitors con el label `release: <nombre_del_release>`.

Si no configuramos el selector, el Prometheus Operator ignorara nuestros ServiceMonitors aunque esten creados en Kubernetes. Los targets no apareceran en Prometheus y las metricas no se recolectaran.

Para solucionarlo, en `scripts/setup.sh` configuramos:

```yaml
prometheus:
  prometheusSpec:
    serviceMonitorNamespaceSelector:
      matchLabels: {}
    serviceMonitorSelector:
      matchLabels: {}
```

Esto hace que Prometheus busque ServiceMonitors en todos los namespaces y sin filtros de labels.

---

## Parte B — PromQL

### 1. Tasa de requests por minuto de gym-members-api en los ultimos 5 minutos

```promql
rate(gym_members_registered_total{servicio="gym-members-api"}[5m])
```

### 2. Latencia p95 del endpoint de registro de miembros

```promql
histogram_quantile(0.95, rate(gym_member_registration_duration_seconds_bucket{servicio="gym-members-api"}[5m]))
```

### 3. Estado UP/DOWN de ambos servicios

```promql
up{application=~"gym-plans-api|gym-members-api"}
```

### 4. Query de negocio: Miembros activos por plan

```promql
gym_active_members{servicio="gym-members-api"}
```

---

## Parte C — Evidencias de Casuisticas

### Casuistica 1 — El Servicio Caido (CrashLoopBackOff)

**Contexto**: Un desarrollador accidentalmente modifica el deployment de gym-plans-api apuntando a un health endpoint inexistente.

**Sintoma**: Los usuarios no pueden crear miembros porque gym-members-api no puede validar planes.

**Activacion**:
```bash
kubectl set env deployment/gym-plans-api ARTIFICIAL_DELAY_MS=999999 -n gym-system
# Luego rompemos el health check
kubectl set probe deployment/gym-plans-api --liveness --readiness -- /dev/null -n gym-system
```

**Diagnostico**: En Grafana, el panel de estado muestra gym-plans-api en DOWN. En Prometheus `/targets`, el target aparece como DOWN. La alerta "GymPlansApiDown" se dispara.

**Resolucion**:
```bash
kubectl rollout undo deployment/gym-plans-api -n gym-system
```

**Leccion**: Los probes de Kubernetes (liveness vs readiness) existen para diferenciar entre "el pod esta vivo pero no listo" vs "el pod esta muerto y hay que reiniciarlo". El liveness probe reinicia el pod; el readiness probe solo lo saca del balanceador.

### Casuistica 2 — El Servicio Lento

**Contexto**: El servicio de planes comienza a responder lento debido a una sobrecarga.

**Sintoma**: Los registros de miembros fallan con timeout porque gym-plans-api no responde a tiempo.

**Activacion**:
```bash
kubectl set env deployment/gym-plans-api ARTIFICIAL_DELAY_MS=3000 -n gym-system
```

**Diagnostico**: En Grafana, el panel "Latencia P95 de planes" muestra valores superiores a 2 segundos. El panel "Errores en registro de miembros" comienza a mostrar actividad. La metrica `gym_plans_api_delay_ms` muestra 3000.

**Resolucion**:
```bash
kubectl set env deployment/gym-plans-api ARTIFICIAL_DELAY_MS=0 -n gym-system
```

**Leccion**: La latencia se propaga entre microservicios. Sin observabilidad (metricas de latencia), es imposible saber cual servicio es el culpable. El timeout en el WebClient (2s) actua como circuito de ruptura.

### Casuistica 3 — Plan Desactivado

**Contexto**: El administrador del gimnasio desactiva un plan que aun tiene miembros activos.

**Sintoma**: Los nuevos miembros no pueden registrarse en el plan "Mensual" porque este fue desactivado.

**Activacion**:
```bash
curl -X PUT http://localhost:30080/api/plans/1 \
  -H "Content-Type: application/json" \
  -d '{"name":"Mensual","price":49.99,"durationMonths":1,"active":false}'
```

Luego intentar registrar un miembro:
```bash
curl -X POST http://localhost:30081/api/members \
  -H "Content-Type: application/json" \
  -d '{"name":"Test User","email":"test@email.com","planId":1}'
```

**Diagnostico**: En Grafana, el panel "Planes activos" baja de 3 a 2. El panel "Errores en registro de miembros" muestra un incremento en errores. La respuesta HTTP es 400 con mensaje "El plan seleccionado no esta activo".

**Resolucion**:
```bash
curl -X PUT http://localhost:30080/api/plans/1 \
  -H "Content-Type: application/json" \
  -d '{"name":"Mensual","price":49.99,"durationMonths":1,"active":true}'
```

**Leccion**: Las reglas de negocio deben validarse en el momento de la operacion. El plan puede cambiar de estado entre la consulta y el registro. La metrica de errores de negocio (`gym.members.registration.errors`) permite detectar estos problemas antes de que escalen.

---

## Parte D — Evidencias del Sistema

### 1. Targets en Prometheus — ambos servicios en UP

```json
// curl -s http://localhost:39090/api/v1/targets | jq '.data.activeTargets[] | select(.labels.job | test("gym")) | {job: .labels.job, health: .health}'
[
  { "job": "gym-members-api", "health": "up" },
  { "job": "gym-plans-api",   "health": "up" }
]
```

Comando de verificacion:
```bash
kubectl port-forward -n monitoring service/kube-prometheus-stack-prometheus 39090:9090 &
curl -s http://localhost:39090/api/v1/targets | jq '.data.activeTargets[] | select(.labels.job | test("gym")) | {job: .labels.job, health}'
```

### 2. Dashboard de Grafana con los paneles funcionando

Dashboard importado en Grafana via API:

```json
// POST /api/dashboards/db
{
  "status": "success",
  "uid": "gym-membership-dashboard",
  "url": "/d/gym-membership-dashboard/gym-membership-system",
  "version": 1
}
```

Acceso: `http://localhost:30300/d/gym-membership-dashboard/gym-membership-system` (admin / gymadmin123)

### 3. Pods en estado Running

```bash
kubectl get pods -n gym-system
# NAME                              READY   STATUS    RESTARTS   AGE
# gym-plans-api-56c86cb75d-c8z6s    1/1     Running   1          69s
# gym-members-api-7499dd98d-g86mj   1/1     Running   0          75m
```

### 4. Metricas recolectadas por Prometheus

```bash
curl -s 'http://localhost:39090/api/v1/label/__name__/values' | jq '.data[] | select(startswith("gym"))'
# => gym_active_members
# => gym_active_plans
# => gym_member_registration_duration_seconds_count
# => gym_member_registration_duration_seconds_max
# => gym_member_registration_duration_seconds_sum
# => gym_members_registered_total
# => gym_members_registration_errors_total
# => gym_plans_api_delay_ms
# => gym_plans_created_total
# => gym_plans_request_duration_seconds_count
# => gym_plans_request_duration_seconds_max
# => gym_plans_request_duration_seconds_sum
# => gym_requests_total
```

### 5. Alerta en estado FIRING (Casuistica 1)

Al disparar la Casuistica 1 (CrashLoopBackOff):

```bash
# 1. Inyectar delay extremo
kubectl set env deployment/gym-plans-api ARTIFICIAL_DELAY_MS=999999 -n gym-system

# 2. Romper el liveness probe
kubectl patch deployment gym-plans-api -n gym-system --type='json' \
  -p='[{"op": "replace", "path": "/spec/template/spec/containers/0/livenessProbe/httpGet/port", "value": 9999}]'

# 3. Pod entra en CrashLoopBackOff
kubectl get pods -n gym-system
# NAME                              READY   STATUS             RESTARTS   AGE
# gym-plans-api-5f6f6b7d56-xsvsr    0/1     CrashLoopBackOff   6          7m
```

```json
// GET /api/v1/alerts (alerta GymPlansApiDown en FIRING)
{
  "labels": { "alertname": "GymPlansApiDown", "severity": "critical" },
  "state": "firing",
  "activeAt": "2026-06-08T02:43:27Z"
}
```

```json
// GET /api/v1/rules (reglas personalizadas)
{
  "groups": [{
    "name": "gym-services",
    "rules": [
      { "name": "GymPlansApiDown", "state": "firing", "type": "alerting" },
      { "name": "GymMembersApiDown", "state": "inactive", "type": "alerting" },
      { "name": "AltaTasaDeErroresEnRegistro", "state": "inactive", "type": "alerting" },
      { "name": "LatenciaAltaEnPlanes", "state": "inactive", "type": "alerting" }
    ]
  }]
}
```

Resolucion:
```bash
kubectl rollout undo deployment/gym-plans-api -n gym-system
```

### 6. Casuistica 2 — Servicio Lento (evidencia funcional)

```bash
# Inyectar delay de 3 segundos
kubectl set env deployment/gym-plans-api ARTIFICIAL_DELAY_MS=3000 -n gym-system

# Intentar registrar miembro (falla por timeout de 2s en WebClient)
curl -X POST http://localhost:38081/api/members \
  -H "Content-Type: application/json" \
  -d '{"name":"SlowTest","email":"slow@test.com","planId":1}'
# Respuesta: HTTP 503 - "No se pudo validar el plan. Servicio de planes no disponible."

# La metrica refleja el delay activo
curl -s http://localhost:38080/metrics | grep gym_plans_api_delay_ms
# => gym_plans_api_delay_ms{application="gym-plans-api",servicio="gym-plans-api",} 3000.0
```

### 7. Casuistica 3 — Plan Desactivado (evidencia funcional)

```bash
# Desactivar plan "Mensual"
curl -X PUT http://localhost:38080/api/plans/1 \
  -H "Content-Type: application/json" \
  -d '{"name":"Mensual","price":49.99,"durationMonths":1,"active":false}'
# Respuesta: {"id":1,"name":"Mensual","price":49.99,"durationMonths":1,"active":false}

# Intentar registrar miembro con plan desactivado
curl -X POST http://localhost:38081/api/members \
  -H "Content-Type: application/json" \
  -d '{"name":"FailTest","email":"fail@test.com","planId":1}'
# Respuesta: HTTP 400 - {"error":"El plan seleccionado no esta activo."}

# Reactivar plan
curl -X PUT http://localhost:38080/api/plans/1 \
  -H "Content-Type: application/json" \
  -d '{"name":"Mensual","price":49.99,"durationMonths":1,"active":true}'
# Respuesta: {"id":1,"name":"Mensual","price":49.99,"durationMonths":1,"active":true}
```

---

## Referencias

- **Spring Initializr**: https://start.spring.io — Generacion de proyectos Spring Boot.
- **Documentacion de Micrometer**: https://docs.micrometer.io/micrometer/reference/concepts/meters.html — Tipos de medidores (Counter, Gauge, Timer, Summary).
- **kube-prometheus-stack (Helm)**: https://github.com/prometheus-community/helm-charts/tree/main/charts/kube-prometheus-stack — Parametros del values.yaml.
- **ServiceMonitor CRD**: https://doc.crds.dev/github.com/prometheus-operator/prometheus-operator/monitoring.coreos.com/ServiceMonitor/v1 — Documentacion del CRD.
- **PromQL Cheatsheet**: https://promql.fyi/ — Referencia rapida de consultas PromQL.
