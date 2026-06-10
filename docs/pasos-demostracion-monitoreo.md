# Pasos para Demostrar el Monitoreo de Microservicios

## Requisitos
- Docker Desktop corriendo
- Minikube
- kubectl
- Helm
- Java 17
- Maven

> **Notas sobre PowerShell:**
> - El comando `curl` en PowerShell es un alias de `Invoke-WebRequest`. Para evitar conflictos, usa `curl.exe` en todos los comandos que siguen.
> - Las URLs de `curl.exe` deben ir entre **comillas dobles** para evitar que espacios accidentales se interpreten como parte del path.
> - Al cambiar variables de entorno del pod (`kubectl set env`) o aplicar patches, el pod se reinicia y los port-forwards se pierden. Hay que volver a abrirlos después de que el pod esté `Running`.

---

## Despliegue del Sistema

### D1. Verificar que Docker Desktop esté corriendo
```powershell
docker version
```

### D2. Iniciar Minikube
```powershell
minikube start --cpus=4 --memory=8192
```
**Esperado:** Minikube iniciado con driver docker

### D3. Configurar Docker para usar el daemon de Minikube
```powershell
minikube docker-env | Invoke-Expression
```
**Importante:** Sin este paso, Minikube no podrá ver las imágenes construidas localmente.

### D4. Construir las imágenes Docker
```powershell
Set-Location -LiteralPath "microservices/gym-plans-api"
mvn clean package -DskipTests
Copy-Item -LiteralPath "target/gym-plans-api-1.0.0.jar" -Destination "app.jar" -Force
docker build -t gym-plans-api:latest .

Set-Location -LiteralPath "../gym-members-api"
mvn clean package -DskipTests
Copy-Item -LiteralPath "target/gym-members-api-1.0.0.jar" -Destination "app.jar" -Force
docker build -t gym-members-api:latest .

Set-Location -LiteralPath "../.."
```
**Esperado:** Imágenes `gym-plans-api:latest` y `gym-members-api:latest` creadas

### D5. Crear namespace
```powershell
kubectl apply -f k8s/namespace.yaml
```

### D6. Limpiar instalaciones previas de kube-prometheus-stack (si existen)
```powershell
helm uninstall kube-prometheus-stack -n gym-system --ignore-not-found
helm uninstall kube-prometheus-stack -n monitoring --ignore-not-found
kubectl delete clusterrole -l app.kubernetes.io/instance=kube-prometheus-stack --ignore-not-found
kubectl delete clusterrolebinding -l app.kubernetes.io/instance=kube-prometheus-stack --ignore-not-found
```

### D7. Instalar kube-prometheus-stack con Helm
```powershell
helm repo add prometheus-community https://prometheus-community.github.io/helm-charts
helm repo update
helm install kube-prometheus-stack prometheus-community/kube-prometheus-stack --namespace gym-system -f scripts/grafana-values.yaml
```
**Esperado:** Release instalado, pods de Prometheus, Grafana y AlertManager en `Running`

### D8. Aplicar manifiestos de la aplicación
```powershell
kubectl apply -f k8s/deployments.yaml
kubectl apply -f k8s/services.yaml
kubectl apply -f k8s/service-monitors.yaml
kubectl apply -f k8s/prometheus-rule.yaml
```

### D9. Esperar que todos los pods estén Running
```powershell
kubectl get pods -n gym-system -w
```
**Esperado:** Los 2 pods de la aplicación más los de kube-prometheus-stack en `Running`

### D10. Abrir port-forward en terminales separadas
Abre **4 terminales** y ejecuta uno en cada una:

```powershell
# Terminal 1 — gym-plans-api
kubectl port-forward service/gym-plans-api 30080:8080 -n gym-system

# Terminal 2 — gym-members-api
kubectl port-forward service/gym-members-api 30081:8081 -n gym-system

# Terminal 3 — Prometheus
kubectl port-forward service/kube-prometheus-stack-prometheus 30200:9090 -n gym-system

# Terminal 4 — Grafana
kubectl port-forward service/kube-prometheus-stack-grafana 30300:80 -n gym-system
```

**Verificación final del despliegue:**

| Servicio | URL |
|----------|-----|
| Gym Plans API | http://localhost:30080 |
| Gym Members API | http://localhost:30081 |
| Prometheus | http://localhost:30200 |
| Grafana | http://localhost:30300 (admin/gymadmin123) |

---

## Paso 1 — Verificar que ambos servicios están UP

### 1.1 Pods en estado Running
```powershell
kubectl get pods -n gym-system
```
**Esperado:** 2 pods con `STATUS: Running` y `READY: 1/1`

### 1.2 Targets en Prometheus
1. Abrir http://localhost:30200/targets
2. Verificar que `gym-plans-api` y `gym-members-api` aparecen con **State: UP**
3. **Captura de pantalla** como evidencia

### 1.3 Health endpoints
```powershell
curl.exe "http://localhost:30080/api/health"
curl.exe "http://localhost:30081/api/health"
```
**Esperado:** `{"status":"UP"}` en ambos

---

## Paso 2 — Generar tráfico y ver métricas en Prometheus

### 2.1 Consultar planes
```powershell
curl.exe "http://localhost:30080/api/plans"
```

### 2.2 Crear un plan
```powershell
curl.exe -X POST "http://localhost:30080/api/plans" -H "Content-Type: application/json" -d '{"name":"Semestral","price":89.99,"durationMonths":6,"active":true}'
```

### 2.3 Registrar un miembro
```powershell
curl.exe -X POST "http://localhost:30081/api/members" -H "Content-Type: application/json" -d '{"name":"Juan Perez","email":"juan@email.com","planId":1}'
```

### 2.4 Generar tráfico adicional para poblar los buckets de latencia
```powershell
for ($i=0; $i -lt 30; $i++) { curl.exe -s "http://localhost:30080/api/plans" > $null }
```
**Esperado:** Las métricas de tipo Timer generan datos de histograma.

### 2.5 Verificar métricas en Prometheus
Ir a http://localhost:30200/graph y ejecutar estas consultas:

| Consulta | Qué muestra |
|----------|-------------|
| `gym_plans_created_total` | Contador de planes creados (debe ser > 0) |
| `gym_active_plans` | Planes activos actuales |
| `gym_members_registered_total` | Miembros registrados |
| `gym_active_members` | Miembros activos |
| `rate(gym_requests_total[1m])` | Tasa de requests por minuto |
| `gym_plans_request_duration_seconds_bucket` | Buckets del histograma de latencia |
| `rate(gym_members_registration_errors_total[5m])` | Errores de registro (debe ser ~0) |

**Captura de pantalla** de al menos 2 consultas como evidencia.

---

## Paso 3 — Ver el Dashboard de Grafana

### 3.1 Abrir el dashboard
1. Ir a http://localhost:30300
2. Login: `admin` / `gymadmin123`
3. Navegar a Dashboards → "Gym Membership System"

### 3.2 Verificar paneles con datos
Cada panel debe mostrar datos:

| Panel | Qué debe verse |
|-------|---------------|
| Estado de servicios | Ambos en **1** (verde) |
| Tasa de requests | Líneas con variación por el tráfico generado |
| Planes activos | Gauge con valor ≥ 2 |
| Miembros activos | Stat con valor ≥ 1 |
| Latencia P95 | Línea con valores en segundos |
| Errores en registro | Cerca de 0 (línea plana) |
| Delay artificial | 0 ms |
| Planes creados totales | Valor ≥ 1 |

**Captura de pantalla** del dashboard completo como evidencia.

---

## Paso 4 — Demostrar alertas (Casuística 1: Servicio Caído)

**Objetivo:** Simular una mala configuración que deja el servicio fuera de servicio y verificar que Prometheus alerta y Grafana lo refleja.

### 4.1 Romper el liveness probe de gym-plans-api
```powershell
kubectl patch deployment gym-plans-api -n gym-system --type='json' -p='[{"op": "replace", "path": "/spec/template/spec/containers/0/livenessProbe/httpGet/port", "value": 9999}]'
```

### 4.2 Verificar que el servicio cae
```powershell
kubectl get pods -n gym-system -w
```
**Esperado:** gym-plans-api entra en `CrashLoopBackOff` (reinicios continuos)

### 4.3 Ver el impacto funcional
```powershell
curl.exe "http://localhost:30081/api/members"
```
**Esperado:** Error 503 o timeout porque gym-members-api no puede validar los planes.

### 4.4 Ver la alerta en Prometheus
1. Ir a http://localhost:30200/alerts
2. Buscar la alerta **GymPlansApiDown**
3. **Esperado:** Estado `FIRING`
4. **Captura de pantalla** como evidencia

### 4.5 Ver impacto en Grafana
1. Panel "Estado de servicios" → gym-plans-api en **0** (rojo)
2. Panel "Tasa de requests" → sin datos de gym-plans-api

### 4.6 Restaurar el servicio
```powershell
kubectl rollout undo deployment/gym-plans-api -n gym-system
```
**Esperado:** Pod vuelve a `Running`, alerta pasa a `INACTIVE`

### 4.7 Verificar recuperación
```powershell
kubectl get pods -n gym-system -w
```
Esperar a que el pod esté `Running` y luego:
```powershell
curl.exe "http://localhost:30080/api/health"
```
**Esperado:** `{"status":"UP"}`

---

## Paso 5 — Demostrar monitoreo de latencia (Casuística 2: Servicio Lento)

**Objetivo:** Simular degradación por sobrecarga en gym-plans-api y ver cómo la latencia se propaga al servicio dependiente.

### 5.1 Inyectar latencia artificial
```powershell
kubectl set env deployment/gym-plans-api ARTIFICIAL_DELAY_MS=3000 -n gym-system
```
**Esperado:** El pod se reinicia con la nueva variable de entorno.

### 5.2 Verificar el delay en la respuesta
```powershell
curl.exe "http://localhost:30080/api/plans"
```
**Esperado:** Respuesta tarda ~3 segundos (antes era instantánea).

### 5.3 Ver el delay en Prometheus
```promql
gym_plans_api_delay_ms
```
**Esperado:** Valor **3000**

### 5.4 Ver en Grafana
1. Panel "Delay artificial configurado" → **3000 ms**
2. Panel "Latencia P95" → pico por encima de 1 segundo

### 5.5 Intentar registrar un miembro (falla por timeout)
```powershell
curl.exe -X POST "http://localhost:30081/api/members" -H "Content-Type: application/json" -d '{"name":"Maria Lopez","email":"maria@email.com","planId":2}'
```
**Esperado:** HTTP **503** después de ~2 segundos (timeout del WebClient, que es menor al delay de 3s).

### 5.6 Ver errores en Prometheus
```promql
rate(gym_members_registration_errors_total[5m])
```
**Esperado:** Pico > 0

### 5.7 Restaurar latencia normal
```powershell
kubectl set env deployment/gym-plans-api ARTIFICIAL_DELAY_MS=0 -n gym-system
```
**Esperado:** Pod se reinicia, delay vuelve a 0.

### 5.8 Verificar recuperación
```powershell
curl.exe "http://localhost:30080/api/plans"
```
**Esperado:** Respuesta instantánea.

---

## Paso 6 — Demostrar monitoreo de errores de negocio (Casuística 3: Plan Desactivado)

**Objetivo:** Simular la desactivación de un plan mientras hay intentos de registro y ver cómo las métricas capturan errores de negocio.

### 6.1 Desactivar un plan
```powershell
curl.exe -X PUT "http://localhost:30080/api/plans/1" -H "Content-Type: application/json" -d '{"name":"Mensual","price":49.99,"durationMonths":1,"active":false}'
```

### 6.2 Verificar en métricas
```promql
gym_active_plans
```
**Esperado:** Baja de **3 a 2**

### 6.3 Intentar registrar con plan desactivado
```powershell
curl.exe -X POST "http://localhost:30081/api/members" -H "Content-Type: application/json" -d '{"name":"Carlos Ruiz","email":"carlos@email.com","planId":1}'
```
**Esperado:** HTTP **400** con mensaje `{"error":"El plan seleccionado no esta activo."}`

### 6.4 Ver errores en Prometheus
```promql
gym_members_registration_errors_total
```
**Esperado:** Contador incrementado en 1 (o más si se intentó varias veces).

### 6.5 Ver en Grafana
Panel "Errores en registro de miembros" → pico positivo en el gráfico.

### 6.6 Reactivar el plan
```powershell
curl.exe -X PUT "http://localhost:30080/api/plans/1" -H "Content-Type: application/json" -d '{"name":"Mensual","price":49.99,"durationMonths":1,"active":true}'
```

### 6.7 Verificar recuperación
```powershell
curl.exe -X POST "http://localhost:30081/api/members" -H "Content-Type: application/json" -d '{"name":"Carlos Ruiz","email":"carlos@email.com","planId":1}'
```
**Esperado:** HTTP 200, miembro registrado exitosamente.

---

## Resumen de Evidencias a Capturar

| # | Evidencia |
|---|-----------|
| 1 | Targets de Prometheus con ambos servicios UP |
| 2 | Consulta PromQL con resultados visibles |
| 3 | Dashboard de Grafana con todos los paneles mostrando datos |
| 4 | Alerta GymPlansApiDown en estado FIRING |
| 5 | Gauge gym_plans_api_delay_ms en 3000 |
| 6 | HTTP 503 por timeout al registrar miembro (Casuística 2) |
| 7 | HTTP 400 al registrar con plan desactivado (Casuística 3) |
| 8 | Contador `gym_members_registration_errors_total` incrementado |
| 9 | Pod en CrashLoopBackOff (Casuística 1) |
| 10 | Dashboard mostrando latencia P95 con datos |
