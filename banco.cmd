@echo off
rem Banco de desenvolvimento, so nesta maquina. Usa o PostgreSQL 17 instalado, em pasta e porta proprias.
rem   banco ligar      cria na primeira vez e liga na porta 5434
rem   banco desligar
setlocal
if "%PG_BIN%"=="" set "PG_BIN=C:\Program Files\PostgreSQL\17\bin"
set "DADOS=%~dp0.banco"
if "%1"=="desligar" goto desligar
if not "%1"=="ligar" (echo Use: banco ligar ^| banco desligar & exit /b 1)

if exist "%DADOS%\PG_VERSION" goto liga
"%PG_BIN%\initdb.exe" -D "%DADOS%" -U postgres -A trust -E UTF8 --locale=C >nul || exit /b 1
:liga
"%PG_BIN%\pg_ctl.exe" -D "%DADOS%" status >nul 2>&1 && (echo Ja estava ligado, porta 5434 & exit /b 0)
"%PG_BIN%\pg_ctl.exe" -D "%DADOS%" -l "%DADOS%\banco.log" -o "-p 5434 -c listen_addresses=127.0.0.1" -w start >nul || exit /b 1
rem o dono nao e superusuario, igual ao que um banco na nuvem entrega
"%PG_BIN%\psql.exe" -h 127.0.0.1 -p 5434 -U postgres -tAc "select 1 from pg_roles where rolname='caderneta'" | findstr 1 >nul && goto pronto
"%PG_BIN%\psql.exe" -q -h 127.0.0.1 -p 5434 -U postgres -c "create role caderneta login createrole" -c "create database caderneta owner caderneta" -c "create database caderneta_teste owner caderneta" || exit /b 1
:pronto
echo Banco ligado, porta 5434
exit /b 0

:desligar
"%PG_BIN%\pg_ctl.exe" -D "%DADOS%" -m fast stop
