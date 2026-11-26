@echo off
chcp 65001 >nul
title Point Blank 2.2.0 崩溃/切物品修复
echo.
echo === Vic's Point Blank 2.2.0 补丁 ===
echo 修复：切物品崩溃、主手持枪后无法切换物品
echo.

set "JAVA=C:\Program Files\Java\latest\jdk-21\bin"
if not exist "%JAVA%\java.exe" set "JAVA=C:\Program Files\Java\jdk-21\bin"
if not exist "%JAVA%\java.exe" (
  where java >nul 2>&1
  if errorlevel 1 (
    echo [错误] 未找到 Java 21，请先安装 JDK 21。
    pause
    exit /b 1
  )
  set "JAVA="
)

set "ASM="
if exist "asm-9.10.1.jar" set "ASM=%~dp0asm-9.10.1.jar"
if "%ASM%"=="" if exist "J:\MC\.minecraft\libraries\org\ow2\asm\asm\9.10.1\asm-9.10.1.jar" set "ASM=J:\MC\.minecraft\libraries\org\ow2\asm\asm\9.10.1\asm-9.10.1.jar"
if "%ASM%"=="" (
  echo [错误] 未找到 asm-9.10.1.jar
  echo 请把该文件放在本目录，或从 Minecraft libraries\org\ow2\asm\asm\9.10.1\ 复制过来。
  pause
  exit /b 1
)

set "JAR="
if not "%~1"=="" set "JAR=%~1"
if "%JAR%"=="" if exist "pointblank-neoforge-1.21-2.2.0.jar" set "JAR=%~dp0pointblank-neoforge-1.21-2.2.0.jar"
if "%JAR%"=="" (
  echo 请把 pointblank-neoforge-1.21-2.2.0.jar 拖到本 bat 上，
  echo 或放在本目录后再运行。
  echo.
  echo 也可命令行：一键修补.bat "完整路径\pointblank-neoforge-1.21-2.2.0.jar"
  pause
  exit /b 1
)

echo 目标: %JAR%
echo.

if "%JAVA%"=="" (
  javac -encoding UTF-8 -cp "%ASM%" -d "%~dp0" "%~dp0PatchPointBlank.java"
) else (
  "%JAVA%\javac.exe" -encoding UTF-8 -cp "%ASM%" -d "%~dp0" "%~dp0PatchPointBlank.java"
)
if errorlevel 1 (
  echo [错误] 编译失败
  pause
  exit /b 1
)

if "%JAVA%"=="" (
  java -cp "%~dp0;%ASM%" PatchPointBlank "%JAR%"
) else (
  "%JAVA%\java.exe" -cp "%~dp0;%ASM%" PatchPointBlank "%JAR%"
)
if errorlevel 1 (
  echo [错误] 修补失败
  pause
  exit /b 1
)

echo.
echo 完成。原文件备份为同目录 .jar.bak
echo 请完全退出游戏后再启动。
pause
