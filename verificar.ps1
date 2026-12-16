<#
.SYNOPSIS
  Compila y prueba TODO el sistema y muestra un resumen. No modifica datos.

  Backend  : mvnw test  (pruebas unitarias + arranque del contexto con H2)
  Frontend : type-check, lint, pruebas (Vitest) y build de producción
  Escritorio: pruebas del servidor local, configuración y respaldos

  Uso (PowerShell, desde la carpeta del proyecto):
    .\verificar.ps1
#>
$ErrorActionPreference = 'Continue'
$Root = $PSScriptRoot
$resultados = [ordered]@{}

function Probar($nombre, $carpeta, $exe, [string[]]$argumentos) {
  Write-Host "`n=== $nombre ===" -ForegroundColor Cyan
  Push-Location (Join-Path $Root $carpeta)
  try {
    & $exe @argumentos
    $resultados[$nombre] = if ($LASTEXITCODE -eq 0) { 'APROBADO' } else { "FALLÓ (código $LASTEXITCODE)" }
  } catch {
    $resultados[$nombre] = "FALLÓ ($($_.Exception.Message))"
  } finally { Pop-Location }
}

Probar 'Backend: pruebas'          'inventario'               '.\mvnw.cmd' @('-B', 'test')
Probar 'Frontend: dependencias'    'Frontend-DelosReyes-main' 'npm.cmd'    @('ci')
Probar 'Frontend: TypeScript'      'Frontend-DelosReyes-main' 'npm.cmd'    @('run', 'type-check')
Probar 'Frontend: lint'            'Frontend-DelosReyes-main' 'npm.cmd'    @('run', 'lint')
Probar 'Frontend: pruebas'         'Frontend-DelosReyes-main' 'npm.cmd'    @('test')
Probar 'Frontend: build'           'Frontend-DelosReyes-main' 'npm.cmd'    @('run', 'build')
Probar 'Escritorio: pruebas'       'desktop'                  'npm.cmd'    @('test')

Write-Host "`n================ RESUMEN ================" -ForegroundColor Cyan
$fallos = 0
foreach ($k in $resultados.Keys) {
  $ok = $resultados[$k] -eq 'APROBADO'
  if (-not $ok) { $fallos++ }
  Write-Host ("{0,-28} {1}" -f $k, $resultados[$k]) -ForegroundColor $(if ($ok) { 'Green' } else { 'Red' })
}
exit $fallos
