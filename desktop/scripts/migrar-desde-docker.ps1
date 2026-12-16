<#
.SYNOPSIS
  Exporta los datos actuales (PostgreSQL en Docker + imágenes) para cargarlos
  en la app de escritorio. NO modifica ni borra nada en Docker.

.DESCRIPTION
  Crea una carpeta con:
    base-de-datos.dump   copia completa de la base delosreyes_erp
    uploads\             fotos de productos y avatares (inventario\uploads)
  Después, en la app de escritorio: Archivo > Restaurar copia de seguridad…
  y elegir el archivo base-de-datos.dump de esa carpeta.

.EXAMPLE
  .\migrar-desde-docker.ps1
  .\migrar-desde-docker.ps1 -Destino D:\respaldo-erp
#>
param(
  [string]$Contenedor = 'delosreyes-db',
  [string]$Destino = (Join-Path ([Environment]::GetFolderPath('Desktop')) ("respaldo-erp-desde-docker-" + (Get-Date -Format 'yyyy-MM-dd_HHmm')))
)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)

$estado = docker inspect -f '{{.State.Running}}' $Contenedor 2>$null
if ($LASTEXITCODE -ne 0 -or $estado -ne 'true') {
  throw "El contenedor '$Contenedor' no está en ejecución. Inícielo con: cd inventario; docker compose up -d"
}

New-Item -ItemType Directory -Force $Destino | Out-Null

Write-Host 'Exportando la base de datos...'
# El dump se genera DENTRO del contenedor y se copia con docker cp
# (redirigir la salida binaria en PowerShell la corrompería).
docker exec $Contenedor pg_dump -U postgres -d delosreyes_erp -Fc -Z 6 -f /tmp/dlr-export.dump
if ($LASTEXITCODE -ne 0) { throw 'pg_dump falló dentro del contenedor' }
docker cp "${Contenedor}:/tmp/dlr-export.dump" (Join-Path $Destino 'base-de-datos.dump')
if ($LASTEXITCODE -ne 0) { throw 'No se pudo copiar el respaldo desde el contenedor' }
docker exec $Contenedor rm -f /tmp/dlr-export.dump | Out-Null

$uploads = Join-Path $Root 'inventario\uploads'
if (Test-Path $uploads) {
  Write-Host 'Copiando imágenes...'
  Copy-Item $uploads (Join-Path $Destino 'uploads') -Recurse -Force
}

$tam = (Get-Item (Join-Path $Destino 'base-de-datos.dump')).Length
@{ createdAt = (Get-Date).ToString('o'); label = 'desde-docker'; dumpBytes = $tam } |
  ConvertTo-Json | Set-Content (Join-Path $Destino 'info.json') -Encoding UTF8

Write-Host "`nListo: $Destino" -ForegroundColor Green
Write-Host 'En la app de escritorio: Archivo > Restaurar copia de seguridad… > base-de-datos.dump'
