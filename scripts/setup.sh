#!/bin/bash
set -euo pipefail

echo "=== Setup del sistema de membresia del gimnasio ==="

# ---- Prerequisitos ----
echo "[1/8] Verificando prerequisitos..."
command -v minikube >/dev/null 2>&1 || { echo "ERROR: minikube no instalado"; exit 1; }
command -v kubectl >/dev/null 2>&1 || { echo "ERROR: kubectl no instalado"; exit 1; }
command -v helm >/dev/null 2>&1 || { echo "ERROR: helm no instalado"; exit 1; }
command -v docker >/dev/null 2>&1 || { echo "ERROR: docker no instalado"; exit 1; }
echo "OK"

# ---- Iniciar Minikube ----
echo "[2/8] Iniciando Minikube..."
minikube start --cpus=4 --memory=8192
minikube addons enable metrics-server
echo "OK"

# ---- Apuntar Docker al daemon de Minikube ----
echo "[3/8] Configurando Docker para usar daemon de Minikube..."
eval $(minikube docker-env)
echo "OK"

# ---- Construir imagenes ----
echo "[4/8] Construyendo imagenes Docker..."
cd microservices/gym-plans-api
docker build -t gym-plans-api:latest .
cd ../gym-members-api
docker build -t gym-members-api:latest .
cd ../..
echo "OK"

# ---- Namespace ----
echo "[5/8] Creando namespace..."
kubectl apply -f k8s/namespace.yaml
echo "OK"

# ---- Stack de monitoreo ----
echo "[6/8] Instalando kube-prometheus-stack..."
helm repo add prometheus-community https://prometheus-community.github.io/helm-charts
helm repo update
cat <<EOF > /tmp/grafana-values.yaml
grafana:
  adminPassword: "gymadmin123"
  service:
    type: NodePort
    nodePort: 30300
prometheus:
  prometheusSpec:
    scrapeInterval: 15s
    evaluationInterval: 15s
    serviceMonitorNamespaceSelector:
      matchLabels: {}
    serviceMonitorSelector:
      matchLabels: {}
    retention: 15d
  service:
    type: NodePort
    nodePort: 30200
alertmanager:
  enabled: true
EOF
helm upgrade --install kube-prometheus-stack prometheus-community/kube-prometheus-stack \
  --namespace monitoring --create-namespace \
  -f /tmp/grafana-values.yaml
echo "OK"

# ---- Aplicar manifests ----
echo "[7/8] Desplegando microservicios..."
kubectl apply -f k8s/deployments.yaml
kubectl apply -f k8s/services.yaml
kubectl apply -f k8s/service-monitors.yaml
kubectl apply -f k8s/prometheus-rule.yaml
echo "OK"

# ---- Esperar pods ----
echo "[8/8] Esperando que los pods esten listos..."
kubectl wait --for=condition=ready pod -l app=gym-plans-api -n gym-system --timeout=120s
kubectl wait --for=condition=ready pod -l app=gym-members-api -n gym-system --timeout=120s
echo "OK"

# ---- URLs ----
echo ""
echo "=== URLs de acceso ==="
echo "Gym Plans API:  http://localhost:30080/api/health"
echo "Gym Members API: http://localhost:30081/api/health"
echo "Prometheus:      http://localhost:30200"
echo "Grafana:         http://localhost:30300  (admin / gymadmin123)"
echo ""
echo "Setup completado exitosamente."
