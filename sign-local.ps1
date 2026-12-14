# Run from the project directory with JDK 17 and Android SDK build-tools 34.
$ErrorActionPreference = 'Stop'
$folder = Join-Path $HOME '.smarttap-tools\signing'
New-Item -Type Directory -Force $folder | Out-Null
$key = Join-Path $folder 'SmartTap.p12'
$sealed = Join-Path $folder 'password.dpapi'
$tools = Join-Path $env:ANDROID_HOME 'build-tools\34.0.0'
if (!(Test-Path $key) -and !(Test-Path $sealed)) {
    $random = New-Object byte[] 32
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($random)
    ConvertTo-SecureString -String ([Convert]::ToBase64String($random)) -AsPlainText -Force |
        ConvertFrom-SecureString | Set-Content $sealed
}
$secret = Get-Content $sealed | ConvertTo-SecureString
$env:SMARTTAP_SIGN = [Net.NetworkCredential]::new('', $secret).Password
try {
    if (!(Test-Path $key)) {
        & keytool -genkeypair -storetype PKCS12 -keystore $key -alias smarttap -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=SmartTap Local' -storepass:env SMARTTAP_SIGN
        if ($LASTEXITCODE) { throw 'Key generation failed' }
    }
    $inputApk = 'app\build\outputs\apk\release\app-release-unsigned.apk'
    New-Item -Type Directory -Force 'dist' | Out-Null
    $apk = 'dist\SmartTap-0.2.0.apk'
    & "$tools\apksigner.bat" sign --ks $key --ks-pass env:SMARTTAP_SIGN --out $apk $inputApk
    if ($LASTEXITCODE) { throw 'Signing failed' }
    & "$tools\apksigner.bat" verify --verbose --print-certs $apk
    if ($LASTEXITCODE) { throw 'Signature verification failed' }
    & "$tools\zipalign.exe" -c 4 $apk
    if ($LASTEXITCODE) { throw 'Alignment check failed' }
    Get-FileHash $apk
} finally {
    Remove-Item Env:SMARTTAP_SIGN
}
