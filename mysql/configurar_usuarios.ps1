# Pone contraseña a root (solo acceso local) y crea el usuario 'voltaje' que usa la app.
# Ejecutar en PowerShell:  powershell -ExecutionPolicy Bypass -File mysql\configurar_usuarios.ps1
$ErrorActionPreference = 'Stop'
$mariadb = 'C:\Program Files\MariaDB 13.1\bin\mariadb.exe'

function Leer-Clave([string]$texto) {
    while ($true) {
        $a = Read-Host -AsSecureString $texto
        $b = Read-Host -AsSecureString 'Repítela'
        $pa = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($a))
        $pb = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($b))
        if ($pa -ne $pb) { Write-Host 'No coinciden, intenta de nuevo.' -ForegroundColor Yellow; continue }
        if ($pa.Length -lt 8) { Write-Host 'Usa al menos 8 caracteres.' -ForegroundColor Yellow; continue }
        if ($pa -match "['\\]") { Write-Host "No uses comillas simples ni '\'." -ForegroundColor Yellow; continue }
        return $pa
    }
}

Write-Host "`n== Configuración de MariaDB para Voltaje ESP32 ==`n" -ForegroundColor Cyan

# ¿root todavía no tiene contraseña?
$rootSinClave = $true
try { & $mariadb -u root --skip-password -e 'SELECT 1' 2>$null | Out-Null; if ($LASTEXITCODE -ne 0) { $rootSinClave = $false } } catch { $rootSinClave = $false }

if ($rootSinClave) {
    $root = Leer-Clave 'Nueva contraseña para root (administrador de MariaDB)'
    $sqlRoot = "ALTER USER 'root'@'localhost' IDENTIFIED BY '$root'; " +
               "ALTER USER IF EXISTS 'root'@'127.0.0.1' IDENTIFIED BY '$root'; " +
               "ALTER USER IF EXISTS 'root'@'::1' IDENTIFIED BY '$root'; " +
               "DROP USER IF EXISTS 'root'@'%'; FLUSH PRIVILEGES;"
    $hostLocal = (hostname).ToLower()
    $sqlRoot += " ALTER USER IF EXISTS 'root'@'$hostLocal' IDENTIFIED BY '$root';"
    & $mariadb -u root --skip-password -e $sqlRoot
    Write-Host 'Contraseña de root guardada.' -ForegroundColor Green
} else {
    $root = Read-Host 'Contraseña actual de root' -AsSecureString
    $root = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($root))
}

$app = Leer-Clave "Contraseña para el usuario 'voltaje' (la escribirás en la app)"
$sqlApp = "CREATE DATABASE IF NOT EXISTS voltaje_esp32 CHARACTER SET utf8mb4; " +
          "CREATE USER IF NOT EXISTS 'voltaje'@'%' IDENTIFIED BY '$app'; " +
          "ALTER USER 'voltaje'@'%' IDENTIFIED BY '$app'; " +
          "GRANT SELECT, INSERT, CREATE ON voltaje_esp32.* TO 'voltaje'@'%'; FLUSH PRIVILEGES;"
$env:MYSQL_PWD = $root
try { & $mariadb -u root -e $sqlApp } finally { Remove-Item Env:MYSQL_PWD }

$ip = (Get-NetIPAddress -AddressFamily IPv4 -InterfaceAlias 'Wi-Fi' -ErrorAction SilentlyContinue).IPAddress
Write-Host "`nListo. En la app -> Ajustes -> Base de datos MySQL:" -ForegroundColor Green
Write-Host "  IP del servidor: $ip"
Write-Host '  Puerto: 3306'
Write-Host '  Base de datos: voltaje_esp32'
Write-Host '  Usuario: voltaje'
Write-Host '  Contraseña: la que acabas de escribir'
