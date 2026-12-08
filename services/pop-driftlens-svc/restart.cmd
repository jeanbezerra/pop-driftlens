@echo off
setlocal EnableExtensions DisableDelayedExpansion
pushd "%~dp0" || exit /b 1

set "EXIT_CODE=1"
set "JAVA_EXE=java"
if defined JAVA_HOME set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
"%JAVA_EXE%" -version >nul 2>&1
if errorlevel 1 goto :failed

rem The terminal overrides .env. Spring Boot uses the same SERVER_PORT value.
if not defined SERVER_PORT if exist ".env" for /f "tokens=1,* delims==" %%A in ('findstr /I /B /C:"SERVER_PORT=" .env') do set "SERVER_PORT=%%B"
if not defined SERVER_PORT set "SERVER_PORT=8080"

echo [1/3] Liberando a porta %SERVER_PORT%...
powershell.exe -NoProfile -Command ^
  "$ErrorActionPreference='Stop'; $port=[int]$env:SERVER_PORT;" ^
  "if ($port -lt 1 -or $port -gt 65535) { throw 'SERVER_PORT deve estar entre 1 e 65535.' };" ^
  "Get-NetTCPConnection -State Listen -ErrorAction Stop | Where-Object LocalPort -eq $port | Select-Object -ExpandProperty OwningProcess -Unique | ForEach-Object { Stop-Process -Id $_ -Force -ErrorAction Stop }"
if errorlevel 1 goto :failed

echo [2/3] Executando testes, empacotando e gerando cobertura HTML...
call mvnw.cmd -B clean verify %*
if errorlevel 1 goto :failed
if not exist "target\app.jar" goto :failed
if not exist "target\site\jacoco\index.html" goto :failed

echo Relatorio: %CD%\target\site\jacoco\index.html
echo [3/3] Iniciando DriftLens na porta %SERVER_PORT%...
"%JAVA_EXE%" -Dfile.encoding=UTF-8 -jar "target\app.jar" "--server.port=%SERVER_PORT%"
set "EXIT_CODE=%ERRORLEVEL%"
goto :end

:failed
echo ERRO: reinicio interrompido. Verifique o Java 25 e as mensagens acima. 1>&2

:end
popd
exit /b %EXIT_CODE%
