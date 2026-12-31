param([switch]$Apply,[switch]$VerifyOnly)
$ErrorActionPreference = 'Stop'
if ($Apply -and $VerifyOnly) { throw 'Choose Apply or VerifyOnly, not both.' }
Set-Location (Join-Path $PSScriptRoot '..')
$projectRoot = Split-Path (Get-Location).Path -Parent
$env:MAVEN_USER_HOME = Join-Path $projectRoot '.maven-user\.m2'
$repository = Join-Path $env:MAVEN_USER_HOME 'repository'
New-Item -ItemType Directory -Path target -Force | Out-Null
& .\mvnw.cmd "-Dmaven.repo.local=$repository" -B dependency:build-classpath '-DincludeScope=runtime' '-Dmdep.outputFile=target/demo-classpath.txt'
if ($LASTEXITCODE -ne 0) { throw 'Could not resolve the existing backend classpath.' }
$classpath = [IO.File]::ReadAllText((Resolve-Path 'target/demo-classpath.txt')).Trim()
New-Item -ItemType Directory -Path target/demo-tool -Force | Out-Null
& (Join-Path $env:JAVA_HOME 'bin/javac.exe') --release 17 -encoding UTF-8 -cp $classpath -d target/demo-tool tools/demo/DemoData.java tools/demo/DemoSeeder.java
if ($LASTEXITCODE -ne 0) { throw 'Demo tool compilation failed.' }
$mode = if ($Apply) { '--apply' } elseif ($VerifyOnly) { '--verify' } else { '--plan' }
& (Join-Path $env:JAVA_HOME 'bin/java.exe') -cp "target/demo-tool;$classpath" DemoSeeder $mode
if ($LASTEXITCODE -ne 0) { throw 'Demo tool stopped safely. No existing rows were intentionally overwritten; inspect the sanitized output.' }
