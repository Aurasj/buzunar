[CmdletBinding()]
param([switch]$BuildOnly, [string]$Serial, [switch]$Offline)
$ErrorActionPreference = 'Stop'
$timer = [Diagnostics.Stopwatch]::StartNew()
function Assert-BuzunarExit([string]$Task) {
    if ($LASTEXITCODE -ne 0) { throw "$Task failed ($LASTEXITCODE). No uninstall will be attempted." }
}
Push-Location $PSScriptRoot
$originalJava = $env:JAVA_HOME
$originalAndroid = $env:ANDROID_HOME
try {
    if (!$env:JAVA_HOME) { $env:JAVA_HOME = [Environment]::GetEnvironmentVariable('JAVA_HOME','Machine') }
    if (!$env:ANDROID_HOME) { $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk" }
    $java = Join-Path $env:JAVA_HOME 'bin\java.exe'
    $signer = "$env:ANDROID_HOME\build-tools\34.0.0\lib\apksigner.jar"
    $adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
    $keys = "$env:LOCALAPPDATA\Buzunar\Signing"
    foreach ($item in @($java,$signer,$adb,"$keys\buzunar.p12","$keys\pass.dpapi")) {
        if (!(Test-Path -LiteralPath $item)) { throw "Missing $item" }
    }
    $tasks = @('-PusbBuild=true','--build-cache','--console=plain',':app:testReleaseUnitTest',':app:assembleRelease')
    if ($Offline) { $tasks += '--offline' }
    & .\gradlew.bat @tasks
    Assert-BuzunarExit 'Build or tests'
    $source = "$PSScriptRoot\app\build\usb\outputs\apk\release\app-release-unsigned.apk"
    $target = "$PSScriptRoot\app\build\usb\outputs\apk\release\Buzunar.apk"
    $password = Get-Content -LiteralPath "$keys\pass.dpapi" | ConvertTo-SecureString
    try {
        $env:BUZUNAR_LOCAL_PASS = [Net.NetworkCredential]::new('',$password).Password
        & $java -jar $signer sign --ks "$keys\buzunar.p12" --ks-key-alias buzunar --ks-pass env:BUZUNAR_LOCAL_PASS --v4-signing-enabled false --out $target $source
        Assert-BuzunarExit 'Signing'
    } finally { Remove-Item Env:BUZUNAR_LOCAL_PASS -ErrorAction SilentlyContinue }
    & $java -jar $signer verify $target
    Assert-BuzunarExit 'Signature verification'
    Write-Host "Signed APK: $target"
    if (!$BuildOnly) {
        $device = @('-d')
        if ($Serial) { $device = @('-s',$Serial) }
        & $adb @device get-state
        Assert-BuzunarExit 'Connect and authorize one USB phone'
        & $adb @device install -r $target
        Assert-BuzunarExit 'Update'
        & $adb @device shell am start -W -n ro.buzunar/.MainActivity
        Assert-BuzunarExit 'Launch'
        Start-Sleep -Seconds 1
        & $adb @device shell pidof ro.buzunar
        Assert-BuzunarExit 'Process check'
    }
    Write-Host ("Done in {0:N1} s" -f $timer.Elapsed.TotalSeconds)
} finally {
    $env:JAVA_HOME = $originalJava
    $env:ANDROID_HOME = $originalAndroid
    Pop-Location
}
