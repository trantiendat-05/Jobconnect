param([switch]$DisableReconciliation)
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
$redactions = @()
$fileValues = @{}
if (Test-Path '.env') {
    Get-Content '.env' | ForEach-Object {
        if ($_ -match '^([^#=]+)=(.*)$') {
            $name = $matches[1].Trim(); $value = $matches[2].Trim()
            $fileValues[$name] = $value
            if ($value.Length -gt 3) { $redactions += $value }
        }
    }
}
if (-not $env:JWT_SECRET_BASE64 -and -not $fileValues['JWT_SECRET_BASE64']) {
    $bytes = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($bytes); $rng.Dispose()
    $env:JWT_SECRET_BASE64 = [Convert]::ToBase64String($bytes)
    Write-Output 'Local session JWT key generated in process memory; configure JWT_SECRET_BASE64 for a stable key.'
}
$env:FLYWAY_ENABLED = 'false'
if ($DisableReconciliation) { $env:STORAGE_RECONCILE_ENABLED = 'false' }
$projectRoot = Split-Path (Get-Location).Path -Parent
$env:MAVEN_USER_HOME = Join-Path $projectRoot '.maven-user\.m2'
$localRepository = Join-Path $env:MAVEN_USER_HOME 'repository'
New-Item -ItemType Directory -Path target -Force | Out-Null
$runArguments = '--spring.flyway.enabled=false --spring.jpa.hibernate.ddl-auto=validate --logging.level.org.hibernate.orm.connections.pooling=OFF'
if ($DisableReconciliation) { $runArguments += ' --jobconnect.storage.reconcile-enabled=false' }
& .\mvnw.cmd "-Dmaven.repo.local=$localRepository" spring-boot:run "-Dspring-boot.run.arguments=$runArguments" 2>&1 | ForEach-Object {
    $line = $_.ToString()
    foreach ($secret in $redactions) { $line = $line.Replace($secret,'[REDACTED]') }
    $line = $line -replace '(jdbc:postgresql:|postgresql://)\S+','[REDACTED DATABASE ADDRESS]'
    $line | Out-File -LiteralPath target/local-runtime.log -Append -Encoding utf8
    if ($line -match 'Started JobConnect|EntityManagerFactory|Tomcat started|BUILD FAILURE|APPLICATION FAILED|Exception|ERROR|HikariPool.*Start completed') { Write-Output $line }
}
