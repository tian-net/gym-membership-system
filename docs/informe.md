# Informe Tecnico — Sistema de Membresia de Gimnasio

## Parte A — Conceptos

### 1. ¿Que es Micrometer y por que se usa en lugar de la libreria directa de Prometheus?

Para mi proyecto use Micrometer, que basicamente es una capa intermedia para las metricas en Java. La ventaja que le vi es que no me ata a Prometheus directamente. Si en un futuro el proyecto quiere cambiar a Datadog o a otra herramienta, solo cambio la dependencia en el pom.xml y el codigo sigue funcionando igual.

En mi codigo lo implemente asi:

```java
this.plansCreatedCounter = Counter.builder("gym.plans.created.total")
    .description("Total de planes creados")
    .tag("servicio", "gym-plans-api")
    .register(meterRegistry);
```

Si hubiera usado la libreria de Prometheus directamente, tendria que reescribir todo si cambio de herramienta. Con Micrometer no paso por eso.

### 2. ¿Cual es la diferencia entre Counter, Gauge y Timer?

En mi proyecto use los tres tipos y esta es mi experiencia:

**Counter**: Solo suma, nunca resta. Lo use para `gym.plans.created.total` en PlanController.java. Cada vez que alguien crea un plan, el contador sube y no baja nunca. Sirve para saber cuantos planes se crearon en total.

**Gauge**: Este si sube y baja. Lo use para `gym.active.plans` que me muestra en tiempo real cuantos planes estan activos. Si desactivo un plan, el gauge baja automaticamente.

**Timer**: Mide cuanto tiempo tarda algo. Lo use para `gym.member.registration.duration` en MemberController.java. Ahi se ve cuanto demora todo el proceso de registrar un miembro, incluyendo la llamada que hace al otro servicio (gym-plans-api).

### 3. ¿Que es un ServiceMonitor y como sabe el Prometheus Operator que monitorear?

El ServiceMonitor es un recurso de Kubernetes (un CRD) que le dice a Prometheus a que servicios tiene que revisarles las metricas. Basicamente es como un letrero que dice "ey, revisa este servicio en tal puerto y tal ruta".

En mi caso, cree dos ServiceMonitors, uno para cada microservicio. El Prometheus Operator los detecta porque en los valores del Helm puse:

```yaml
serviceMonitorSelector:
  matchLabels: {}
```

Eso hace que el Operador busque ServiceMonitors sin importar sus labels. Cuando encuentra uno, mira el selector que tiene (ej: `app: gym-plans-api`), busca el Service que coincida, y automaticamente configura el scrape hacia `/metrics`.

### 4. ¿Cual es la diferencia entre liveness probe y readiness probe?

En el deployment de mis servicios configure los dos y aprendi la diferencia practica:

**Liveness probe**: Revisa si el contenedor esta vivo. Si falla, Kubernetes lo mata y lo vuelve a iniciar. Lo puse con un delay de 15 segundos porque no quiero que mate el contenedor mientras la app esta arrancando.

**Readiness probe**: Revisa si el contenedor esta listo para recibir trafico. Si falla, Kubernetes lo saca del Service (no le llegan request), pero el contenedor sigue corriendo. Lo puse con un delay de 5 segundos y mas frecuente.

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

### 5. ¿Por que es necesario apuntar Docker al daemon de Minikube antes de construir las imagenes?

Esto me dio problemas al principio. Minikube corre su propio Docker adentro, no usa el del host. Si construia las imagenes con mi Docker de Windows, Minikube no podia verlas. La solucion es ejecutar `eval $(minikube docker-env)` que cambia las variables de entorno para que Docker use el daemon de Minikube.

Por eso tambien puse `imagePullPolicy: Never` en los deployments, porque la imagen solo existe ahi adentro, no en Docker Hub.

### 6. ¿Que ocurre si no configuras el selector de ServiceMonitors en el values.yaml del chart?

Esto me paso y no entendia por que no aparecian mis targets en Prometheus. Por defecto, el chart de kube-prometheus-stack solo busca ServiceMonitors que tengan el label `release: <nombre_del_release>`. Mis ServiceMonitors no tenian ese label, asi que los ignoraba.

La solucion fue configurar el selector en los valores del Helm:
```yaml
prometheus:
  prometheusSpec:
    serviceMonitorNamespaceSelector:
      matchLabels: {}
    serviceMonitorSelector:
      matchLabels: {}
```

Con `matchLabels: {}` acepta todos los ServiceMonitors sin importar sus labels.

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

## SECCION 5 — Las 3 Casuisticas

### Casuistica 1 — El Servicio Caido (CrashLoopBackOff)

**Contexto narrativo**: Un desarrollador accidentalmente cambio el deployment de gym-plans-api y el health endpoint quedo mal. Los usuarios no podian crear miembros porque gym-members-api no podia validar los planes. Esto simula un error de configuracion tipico en entornos compartidos donde alguien modifica un deployment sin revision.

**Sintoma**: Los usuarios finales no pueden registrar nuevos miembros en el gimnasio. La API de miembros responde con error 503 al intentar validar el plan seleccionado. El pod de gym-plans-api entra en CrashLoopBackOff con reinicios continuos.

**Activacion**:
```bash
kubectl set env deployment/gym-plans-api ARTIFICIAL_DELAY_MS=999999 -n gym-system
kubectl patch deployment gym-plans-api -n gym-system --type='json' \
  -p='[{"op": "replace", "path": "/spec/template/spec/containers/0/livenessProbe/httpGet/port", "value": 9999}]'
```

**Diagnostico**: En Prometheus, el target de gym-plans-api aparece como DOWN. La alerta "GymPlansApiDown" se dispara y pasa a estado FIRING. En Grafana se observa que el dashboard deja de recibir metricas de ese servicio.

**Resolucion**:
```bash
kubectl rollout undo deployment/gym-plans-api -n gym-system
```

**Leccion tecnica**: La diferencia entre liveness y readiness es fundamental. El liveness probe mata y reinicia el contenedor si falla, mientras que el readiness solo lo saca del balanceador de carga. Una mala configuracion del probe puede tumbar todo un servicio. Para eso existen los probes de Kubernetes y es crucial entender cuando usar cada uno.

### Casuistica 2 — El Servicio Lento

**Contexto narrativo**: El servicio de planes (gym-plans-api) empieza a degradarse por sobrecarga, respondiendo cada vez mas lento. Esto simula un escenario real donde un servicio dependiente se vuelve un cuello de botella.

**Sintoma**: Los registros de miembros fallan intermitentemente. El usuario final recibe HTTP 503 "Servicio de planes no disponible" al intentar registrarse. La aplicacion no se cae, pero queda practicamente inutilizable.

**Activacion**:
```bash
kubectl set env deployment/gym-plans-api ARTIFICIAL_DELAY_MS=3000 -n gym-system
```

**Diagnostico**: Al intentar registrar un miembro, gym-members-api responde HTTP 503. En las metricas se observa `gym_plans_api_delay_ms` en 3000 (Gauge expuesto). El Timer `gym.member.registration.duration` muestra latencias por encima de los 2 segundos. La alerta configurada en Prometheus detecta el aumento de latencia.

**Resolucion**:
```bash
kubectl set env deployment/gym-plans-api ARTIFICIAL_DELAY_MS=0 -n gym-system
```

**Leccion tecnica**: La latencia se propaga entre microservicios. Sin metricas de latencia es imposible aislar cual servicio es el culpable. El timeout de 2s en el WebClient actua como mecanismo de resiliencia para no dejar colgadas las peticiones. La metrica Gauge del delay permite ver en tiempo real el estado del servicio.

### Casuistica 3 — Plan Desactivado (propia)

**Contexto narrativo**: El administrador del gimnasio desactiva el plan "Mensual" porque ya no quiere ofrecerlo, pero aun hay intentos de registro con ese plan. Esto simula una situacion de negocio real donde un producto se descontinua pero los clientes aun intentan contratarlo.

**Sintoma**: Los nuevos miembros no pueden registrarse en el plan "Mensual". La API rechaza la solicitud con un mensaje claro, pero la experiencia de usuario se ve afectada porque no se le informa por que el plan no esta disponible.

**Activacion**:
```bash
curl -X PUT http://localhost:30080/api/plans/1 \
  -H "Content-Type: application/json" \
  -d '{"name":"Mensual","price":49.99,"durationMonths":1,"active":false}'
```

**Diagnostico**: La respuesta es HTTP 400 con `{"error":"El plan seleccionado no esta activo."}`. En las metricas, `gym_active_plans` (Gauge) baja de 3 a 2. El contador `gym.members.registration.errors` se incrementa con cada intento fallido.

**Resolucion**:
```bash
curl -X PUT http://localhost:30080/api/plans/1 \
  -H "Content-Type: application/json" \
  -d '{"name":"Mensual","price":49.99,"durationMonths":1,"active":true}'
```

**Leccion tecnica**: Las reglas de negocio deben validarse en el momento de la operacion, no en una cache. El plan puede cambiar entre la consulta inicial y el registro. La metrica de errores de registro permite detectar este tipo de problemas de forma proactive. Sin monitoreo, el administrador nunca sabria que los registros estan fallando por un plan desactivado.

## Parte D — Evidencias del Sistema

### 1. Targets en Prometheus — ambos servicios en UP

Se puede ver en la captura que ambos servicios (gym-plans-api y gym-members-api) aparecen con health UP en Prometheus.

![Prometheus Targets](captura-targets.png)

### 2. Dashboard de Grafana

El dashboard "Gym Membership System" fue importado exitosamente y muestra los paneles configurados.

![Grafana Dashboard](captura-dashboard.png)

### 3. Pods en estado Running

Ambos pods estan en estado Running y listos para recibir trafico.

![Pods Running](captura-pods.png)

### 4. Alerta en estado FIRING

Al romper el liveness probe de gym-plans-api, la alerta "GymPlansApiDown" paso a estado FIRING correctamente.

![Alerta FIRING](captura-alerta.png)

## Referencias

- **Spring Initializr**: https://start.spring.io
- **Documentacion de Micrometer**: https://docs.micrometer.io/micrometer/reference/concepts/meters.html
- **kube-prometheus-stack (Helm)**: https://github.com/prometheus-community/helm-charts/tree/main/charts/kube-prometheus-stack
- **ServiceMonitor CRD**: https://doc.crds.dev/github.com/prometheus-operator/prometheus-operator/monitoring.coreos.com/ServiceMonitor/v1
- **PromQL Cheatsheet**: https://promql.fyi/
