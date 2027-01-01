# Builds the add-on and starts the demo on http://localhost:8080
# Uses JDK 21 for this process only; system settings are not changed.
param([string]$Jdk = 'C:\app\jbrsdk_jcef-21.0.8-windows-x64-b895.146')
$ErrorActionPreference = 'Stop'
if (-not (Test-Path $Jdk)) { $Jdk = $env:JAVA_HOME }
$env:JAVA_HOME = $Jdk
$env:Path = "$Jdk\bin;$env:Path"
Set-Location $PSScriptRoot
mvn -q install -DskipTests
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Set-Location interactive-report-demo
mvn spring-boot:run
