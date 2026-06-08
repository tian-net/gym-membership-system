param(
    [string]$Target = "all",
    [int]$Requests = 50
)

Write-Host "=== Generando trafico hacia el sistema de membresia ==="
Write-Host "Target: $Target"
Write-Host "Requests: $Requests"

$pf1 = Start-Job -ScriptBlock { kubectl port-forward -n gym-system service/gym-plans-api 38080:8080 }
$pf2 = Start-Job -ScriptBlock { kubectl port-forward -n gym-system service/gym-members-api 38081:8081 }
Start-Sleep -Seconds 5

$PLANS_URL = "http://127.0.0.1:38080"
$MEMBERS_URL = "http://127.0.0.1:38081"

if ($Target -in @("plans", "all")) {
    Write-Host "--- Consultando gym-plans-api ---"
    for ($i = 1; $i -le $Requests; $i++) {
        switch ($i % 4) {
            0 {
                $body = "{`"name`":`"Plan Stress $i`",`"price`":99.99,`"durationMonths`":1}"
                $r = Invoke-RestMethod -Uri "$PLANS_URL/api/plans" -Method Post -ContentType "application/json" -Body $body -ErrorAction SilentlyContinue
            }
            1 {
                $r = Invoke-RestMethod -Uri "$PLANS_URL/api/plans" -ErrorAction SilentlyContinue
            }
            2 {
                $r = Invoke-RestMethod -Uri "$PLANS_URL/api/plans/$($i % 5 + 1)" -ErrorAction SilentlyContinue
            }
            3 {
                $body = "{`"name`":`"Updated Plan $i`",`"price`":49.99,`"durationMonths`":1,`"active`":true}"
                $r = Invoke-RestMethod -Uri "$PLANS_URL/api/plans/$($i % 5 + 1)" -Method Put -ContentType "application/json" -Body $body -ErrorAction SilentlyContinue
            }
        }
        Write-Host "  request $i/$Requests"
    }
}

if ($Target -in @("members", "all")) {
    Write-Host "--- Consultando gym-members-api ---"
    for ($i = 1; $i -le $Requests; $i++) {
        switch ($i % 3) {
            0 {
                $body = "{`"name`":`"Miembro Stress $i`",`"email`":`"stress$i@email.com`",`"planId`":$($i % 3 + 1)}"
                $r = Invoke-RestMethod -Uri "$MEMBERS_URL/api/members" -Method Post -ContentType "application/json" -Body $body -ErrorAction SilentlyContinue
            }
            1 {
                $r = Invoke-RestMethod -Uri "$MEMBERS_URL/api/members" -ErrorAction SilentlyContinue
            }
            2 {
                $r = Invoke-RestMethod -Uri "$MEMBERS_URL/api/members/$($i % 3 + 1)" -ErrorAction SilentlyContinue
            }
        }
        Write-Host "  request $i/$Requests"
    }
}

Stop-Job $pf1; Remove-Job $pf1
Stop-Job $pf2; Remove-Job $pf2

Write-Host "Trafico generado completado."
