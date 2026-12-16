<#
.SYNOPSIS
  Prepara todo lo que va dentro del instalador y (opcional) genera el .exe.

.DESCRIPTION
  Se ejecuta UNA vez en la PC de desarrollo (con Internet). El instalador
  resultante funciona en la PC del cliente SIN Internet.

  1. Compila y prueba el backend      -> resources\backend\erp.jar
  2. Prueba y compila el frontend     -> resources\frontend\
  3. Crea un Java 17 recortado (jlink) -> resources\jre\
  4. Extrae PostgreSQL 16 portable     -> resources\pgsql\
  5. Prueba la app de escritorio y, con -Instalador, genera dist\DeLosReyesERP-Setup-x.y.z.exe

.PARAMETER PgZip
  Zip de los binarios de PostgreSQL 16 para Windows x64 (EnterpriseDB,
  "zip archive"): https://www.enterprisedb.com/download-postgresql-binaries
  Solo se necesita la primera vez (luego queda en resources\pgsql).

.EXAMPLE
  .\preparar-recursos.ps1 -PgZip C:\Descargas\postgresql-16.6-1-windows-x64-binaries.zip -Instalador
#>
param(
  [string]$PgZip = "",
  [switch]$SinPruebas,
  [switch]$Instalador
)

$ErrorActionPreference = 'Stop'
$Desktop  = Split-Path -Parent $PSScriptRoot
$Root     = Split-Path -Parent $Desktop
$Backend  = Join-Path $Root 'inventario'
$Frontend = Join-Path $Root 'Frontend-DelosReyes-main'
$Res      = Join-Path $Desktop 'resources'

function Paso($texto) { Write-Host "`n=== $texto ===" -ForegroundColor Cyan }
function Ejecutar($exe, [string[]]$argumentos) {
  & $exe @argumentos
  if ($LASTEXITCODE -ne 0) { throw "Falló: $exe $($argumentos -join ' ') (código $LASTEXITCODE)" }
}

# ── 1. Backend ──────────────────────────────────────────────
Paso 'Backend: compilar y probar'
Push-Location $Backend
try {
  $mvnArgs = @('-B', 'clean', 'package')
  if ($SinPruebas) { $mvnArgs += '-DskipTests' }
  Ejecutar '.\mvnw.cmd' $mvnArgs
  $jar = Get-ChildItem 'target\*.jar' | Where-Object { $_.Name -notlike '*.original' } | Select-Object -First 1
  if (-not $jar) { throw 'No se generó el .jar del backend' }
  New-Item -ItemType Directory -Force (Join-Path $Res 'backend') | Out-Null
  Copy-Item $jar.FullName (Join-Path $Res 'backend\erp.jar') -Force
  Write-Host "OK -> resources\backend\erp.jar ($([math]::Round($jar.Length/1MB,1)) MB)"
} finally { Pop-Location }

# ── 2. Frontend ─────────────────────────────────────────────
Paso 'Frontend: instalar, probar y compilar'
Push-Location $Frontend
try {
  Ejecutar 'npm.cmd' @('ci')
  Ejecutar 'npm.cmd' @('run', 'type-check')
  Ejecutar 'npm.cmd' @('run', 'lint')
  if (-not $SinPruebas) { Ejecutar 'npm.cmd' @('test') }
  Ejecutar 'npm.cmd' @('run', 'build')
  $dest = Join-Path $Res 'frontend'
  if (Test-Path $dest) { Remove-Item $dest -Recurse -Force }
  Copy-Item 'dist' $dest -Recurse
  Write-Host 'OK -> resources\frontend'
} finally { Pop-Location }

# ── 3. Java recortado ──────────────────────────────────────
Paso 'Java (JRE) para el backend'
$jreJava = Join-Path $Res 'jre\bin\java.exe'
if (Test-Path $jreJava) {
  Write-Host 'Ya existe resources\jre (se reutiliza). Bórrela para regenerarla.'
} else {
  $jlink = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin\jlink.exe' } else { (Get-Command jlink.exe -ErrorAction SilentlyContinue).Source }
  if (-not $jlink -or -not (Test-Path $jlink)) { throw 'No se encontró jlink.exe. Instale un JDK 17 o superior y defina JAVA_HOME.' }
  $modulos = 'java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,' +
             'java.net.http,java.prefs,java.rmi,java.scripting,java.security.jgss,java.security.sasl,java.sql,' +
             'java.transaction.xa,java.xml,jdk.charsets,jdk.crypto.ec,jdk.localedata,jdk.management,' +
             'jdk.naming.dns,jdk.unsupported,jdk.zipfs'
  # Solo los módulos que existen en el JDK instalado (algunos cambian entre versiones)
  $javaExe = Join-Path (Split-Path $jlink) 'java.exe'
  $disponibles = (& $javaExe --list-modules) | ForEach-Object { ($_ -split '@')[0] }
  $modulos = ($modulos -split ',' | Where-Object { $disponibles -contains $_ }) -join ','
  Ejecutar $jlink @('--add-modules', $modulos, '--strip-debug', '--no-man-pages', '--no-header-files',
                    '--compress=2', '--output', (Join-Path $Res 'jre'))
  Write-Host 'OK -> resources\jre'
}

# ── 4. PostgreSQL portable ─────────────────────────────────
Paso 'PostgreSQL 16 portable'
$pgCtl = Join-Path $Res 'pgsql\bin\pg_ctl.exe'
if (Test-Path $pgCtl) {
  Write-Host 'Ya existe resources\pgsql (se reutiliza).'
} else {
  if (-not $PgZip -or -not (Test-Path $PgZip)) {
    throw "Falta PostgreSQL. Descargue los binarios de PostgreSQL 16 para Windows x64 (zip) desde`n" +
          "https://www.enterprisedb.com/download-postgresql-binaries y ejecute:`n" +
          "  .\preparar-recursos.ps1 -PgZip <ruta-del-zip>"
  }
  $tmp = Join-Path $env:TEMP ("dlr-pg-" + [guid]::NewGuid())
  Expand-Archive $PgZip -DestinationPath $tmp
  $pgsql = Join-Path $tmp 'pgsql'
  if (-not (Test-Path (Join-Path $pgsql 'bin\pg_ctl.exe'))) { throw 'El zip no contiene pgsql\bin\pg_ctl.exe' }
  # Lo que no se necesita para funcionar (pgAdmin, StackBuilder, documentación, símbolos)
  foreach ($sobra in 'pgAdmin 4', 'StackBuilder', 'doc', 'include', 'symbols') {
    $p = Join-Path $pgsql $sobra
    if (Test-Path $p) { Remove-Item $p -Recurse -Force }
  }
  Move-Item $pgsql (Join-Path $Res 'pgsql')
  Remove-Item $tmp -Recurse -Force
  $version = & (Join-Path $Res 'pgsql\bin\postgres.exe') --version
  if ($version -notmatch ' 16\.') { Write-Warning "Se esperaba PostgreSQL 16 y se obtuvo: $version" }
  Write-Host "OK -> resources\pgsql ($version)"
}

# ── 5. App de escritorio ───────────────────────────────────
Paso 'App de escritorio: dependencias y pruebas'
Push-Location $Desktop
try {
  Ejecutar 'npm.cmd' @('install', '--no-audit', '--no-fund')
  Ejecutar 'npm.cmd' @('test')
  if ($Instalador) {
    Paso 'Generando instalador'
    Ejecutar 'npm.cmd' @('run', 'dist')
    Get-ChildItem 'dist\*.exe' | ForEach-Object { Write-Host "Instalador: $($_.FullName)" -ForegroundColor Green }
  } else {
    Write-Host "`nListo. Para probar sin instalar:  cd desktop; npm start"
    Write-Host 'Para generar el instalador:        .\scripts\preparar-recursos.ps1 -Instalador'
  }
} finally { Pop-Location }
