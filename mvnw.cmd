@REM ----------------------------------------------------------------------------
@REM Maven Wrapper (modo "only-script") para Windows: baixa a distribuicao do
@REM Maven definida em .mvn\wrapper\maven-wrapper.properties para
@REM %USERPROFILE%\.m2\wrapper\dists na primeira execucao e repassa os argumentos.
@REM Variavel opcional: MAVEN_USER_HOME (padrao %USERPROFILE%\.m2)
@REM ----------------------------------------------------------------------------
@echo off
setlocal

set "MVNW_BASEDIR=%~dp0"
if "%MVNW_BASEDIR:~-1%"=="\" set "MVNW_BASEDIR=%MVNW_BASEDIR:~0,-1%"

set "MVN_CMD="
for /f "usebackq delims=" %%i in (`powershell -NoProfile -NonInteractive -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; $props=Get-Content -Raw -LiteralPath '%MVNW_BASEDIR%\.mvn\wrapper\maven-wrapper.properties'; $url=([regex]::Match($props,'distributionUrl=(\S+)')).Groups[1].Value; if(-not $url){throw 'distributionUrl ausente'}; $name=[IO.Path]::GetFileNameWithoutExtension($url) -replace '-bin$',''; $userHome=if($env:MAVEN_USER_HOME){$env:MAVEN_USER_HOME}else{Join-Path $env:USERPROFILE '.m2'}; $dist=Join-Path $userHome ('wrapper\dists\'+$name); $mvn=Join-Path $dist ($name+'\bin\mvn.cmd'); if(-not (Test-Path -LiteralPath $mvn)){ [Console]::Error.WriteLine('mvnw: baixando '+$url); $null=New-Item -ItemType Directory -Force -Path $dist; $zip=Join-Path $env:TEMP ($name+'-'+[guid]::NewGuid().ToString()+'.zip'); [Net.ServicePointManager]::SecurityProtocol=[Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -UseBasicParsing -Uri $url -OutFile $zip; Expand-Archive -Force -LiteralPath $zip -DestinationPath $dist; Remove-Item -Force -LiteralPath $zip }; Write-Output $mvn"`) do set "MVN_CMD=%%i"

if not defined MVN_CMD (
  echo mvnw: nao foi possivel preparar o Maven 1>&2
  exit /b 1
)

set "MAVEN_PROJECTBASEDIR=%MVNW_BASEDIR%"
call "%MVN_CMD%" %*
exit /b %ERRORLEVEL%
