@echo off
set type=%1
if "%type%"=="" set /p type="Nhap loai build (debug/release): "

if "%type%"=="debug" (
    set task=assembleDebug
) else if "%type%"=="release" (
    set task=assembleRelease
    if not exist "KeySign\keystore.properties" (
        if "%KAORIOS_KEYSTORE_PATH%"=="" (
            echo.
            echo [!] Chua cau hinh KeySign\keystore.properties hoac bien moi truong KAORIOS_*; APK release se khong duoc ky.
            echo.
        )
    )
) else (
    echo Loai build khong hop le! Vui long nhap 'debug' hoac 'release'.
    pause
    exit /b 1
)

echo.
echo [*] Dang build %type% cho ca Framework va App...
echo.

call gradlew :framework:%task% :app:%task%

if %ERRORLEVEL% NEQ 0 (
    echo.
    echo [!] Build THAT BAI! Vui long kiem tra loi code.
    pause
    exit /b %ERRORLEVEL%
)

if not exist "build\output" mkdir "build\output"

echo.
echo [*] Dang gom file ket qua vao build\output...

:: Copy Framework (APK)
if exist "framework\build\outputs\apk\%type%\framework-%type%.apk" (
    copy /Y "framework\build\outputs\apk\%type%\framework-%type%.apk" "build\output\" >nul
) else (
    copy /Y "framework\build\outputs\apk\%type%\framework-release-unsigned.apk" "build\output\framework-release.apk" >nul
)

:: Copy App (APK)
if exist "app\build\outputs\apk\%type%\app-%type%.apk" (
    copy /Y "app\build\outputs\apk\%type%\app-%type%.apk" "build\output\" >nul
) else (
    copy /Y "app\build\outputs\apk\%type%\app-release-unsigned.apk" "build\output\app-release.apk" >nul
)

echo.
echo ======================================================
echo   BUILD THANH CONG!
echo ======================================================
echo  Files ket qua nam tai: build\output\
echo.
echo  1. Framework: framework-%type%.apk
echo     - Giai nen APK nay lay file 'classes.dex'
echo     - Day la file "Fat DEX" da chua ca LSParanoid Core
echo.
echo  2. App: app-%type%.apk
if "%type%"=="release" echo     - Da ky release ^(neu da cau hinh KeySign\keystore.properties hoac bien moi truong KAORIOS_*^)
echo     - Cai dat APK nay vao may sau khi da import Framework
echo ======================================================
echo.
pause
