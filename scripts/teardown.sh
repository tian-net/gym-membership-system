#!/bin/bash
set -euo pipefail

MODE=${1:-soft}

echo "=== Teardown del sistema de membresia ==="

echo "[1/3] Eliminando recursos de Kubernetes..."
kubectl delete -f k8s/prometheus-rule.yaml --ignore-not-found
kubectl delete -f k8s/service-monitors.yaml --ignore-not-found
kubectl delete -f k8s/services.yaml --ignore-not-found
kubectl delete -f k8s/deployments.yaml --ignore-not-found
kubectl delete -f k8s/namespace.yaml --ignore-not-found
echo "OK"

echo "[2/3] Eliminando stack de monitoreo..."
helm uninstall kube-prometheus-stack --namespace monitoring --ignore-not-found
kubectl delete namespace monitoring --ignore-not-found
echo "OK"

if [ "$MODE" = "hard" ]; then
    echo "[3/3] Eliminando cluster de Minikube..."
    minikube delete
    echo "OK"
else
    echo "[3/3] Cluster conservado. Usa: $0 hard  para eliminar el cluster."
fi

echo "Teardown completado."
