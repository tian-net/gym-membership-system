#!/bin/bash
# Script de carga para generar trafico hacia los microservicios del gimnasio
# Uso: bash stress.sh [target] [requests]
#   target:  plans|members|all   (default: all)
#   requests: numero de peticiones (default: 50)

TARGET=${1:-all}
REQUESTS=${2:-50}
PLANS_URL=${PLANS_URL:-"http://localhost:30080"}
MEMBERS_URL=${MEMBERS_URL:-"http://localhost:30081"}

echo "=== Generando trafico hacia el sistema de membresia ==="
echo "Target: $TARGET"
echo "Requests: $REQUESTS"
echo ""

case $TARGET in
  plans|all)
    echo "--- Consultando gym-plans-api ---"
    for i in $(seq 1 $REQUESTS); do
      case $((i % 4)) in
        0) curl -s -o /dev/null -w "%{http_code}" -X POST "$PLANS_URL/api/plans" \
             -H "Content-Type: application/json" \
             -d "{\"name\":\"Plan Stress $i\",\"price\":99.99,\"durationMonths\":1}" ;;
        1) curl -s -o /dev/null -w "%{http_code}" "$PLANS_URL/api/plans" ;;
        2) curl -s -o /dev/null -w "%{http_code}" "$PLANS_URL/api/plans/$((i % 5 + 1))" ;;
        3) curl -s -o /dev/null -w "%{http_code}" "$PLANS_URL/api/plans/$((i % 5 + 1))" \
             -X PUT -H "Content-Type: application/json" \
             -d "{\"name\":\"Updated Plan $i\",\"price\":49.99,\"durationMonths\":1,\"active\":true}" ;;
      esac
      echo "  request $i/$REQUESTS"
    done
    ;;
esac

case $TARGET in
  members|all)
    echo "--- Consultando gym-members-api ---"
    for i in $(seq 1 $REQUESTS); do
      case $((i % 3)) in
        0) curl -s -o /dev/null -w "%{http_code}" -X POST "$MEMBERS_URL/api/members" \
             -H "Content-Type: application/json" \
             -d "{\"name\":\"Miembro Stress $i\",\"email\":\"stress$i@email.com\",\"planId\":$((i % 3 + 1))}" ;;
        1) curl -s -o /dev/null -w "%{http_code}" "$MEMBERS_URL/api/members" ;;
        2) curl -s -o /dev/null -w "%{http_code}" "$MEMBERS_URL/api/members/$((i % 3 + 1))" ;;
      esac
      echo "  request $i/$REQUESTS"
    done
    ;;
esac

echo ""
echo "Trafico generado completado."
