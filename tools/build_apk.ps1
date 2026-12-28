param(
    [switch]$Force,
    [switch]$Clean,
    [switch]$OpenFolder
)

$ErrorActionPreference = "Stop"
$ExpectedSha256 = "880094667cc30615775e70996b1070e3a49a52e3a25cdc513348dad7008ebd60"

$RepoRoot = Split-Path -Parent $PSScriptRoot
Push-Location $RepoRoot
try {
    # 1. Read versionCode and versionName from app/build.gradle.kts
    $GradleFile = Join-Path $RepoRoot "app\build.gradle.kts"
    $GradleText = Get-Content $GradleFile -Raw
    if ($GradleText -notmatch 'versionCode\s*=\s*(\d+)') {
        throw "Could not parse versionCode from app/build.gradle.kts"
    }
    $VersionCode = [int]$Matches[1]

    if ($GradleText -notmatch 'versionName\s*=\s*"([^"]+)"') {
        throw "Could not parse versionName from app/build.gradle.kts"
    }
    $VersionName = $Matches[1]

    Write-Host "==> Preparing PlantBuddy release v$VersionName (versionCode=$VersionCode)" -ForegroundColor Cyan

    # 2. Prevent accidental duplicate version builds unless -Force is passed
    $ReleaseDir = Join-Path $RepoRoot "release"
    $TargetApk = Join-Path $ReleaseDir "PlantBuddy-v$VersionName.apk"
    if ((Test-Path $TargetApk) -and (-not $Force)) {
        throw "release\PlantBuddy-v$VersionName.apk already exists! For a new update that installs over the old app, bump versionCode (+1) and versionName in app/build.gradle.kts first (or pass -Force to rebuild v$VersionName)."
    }

    # 3. Validate local.properties (Supabase configuration)
    $LocalPropsPath = Join-Path $RepoRoot "local.properties"
    if (-not (Test-Path $LocalPropsPath)) {
        throw "Missing local.properties at $LocalPropsPath"
    }
    $LocalPropsLines = Get-Content $LocalPropsPath
    $Props = @{}
    foreach ($line in $LocalPropsLines) {
        if ($line -match '^\s*([^#=]+?)\s*=\s*(.*)$') {
            $Props[$Matches[1].Trim()] = $Matches[2].Trim()
        }
    }
    if ($Props["USE_SUPABASE"] -ne "true") {
        throw "USE_SUPABASE is not 'true' in local.properties. Set USE_SUPABASE=true before building a release APK."
    }
    if ([string]::IsNullOrWhiteSpace($Props["SUPABASE_URL"]) -or [string]::IsNullOrWhiteSpace($Props["SUPABASE_PUBLISHABLE_KEY"])) {
        throw "SUPABASE_URL or SUPABASE_PUBLISHABLE_KEY is blank in local.properties."
    }

    # 4. Validate release keystore configuration
    $KeystorePropsPath = Join-Path $RepoRoot "keystore\keystore.properties"
    if (-not (Test-Path $KeystorePropsPath)) {
        throw "Missing keystore\keystore.properties. Release signing is required so future updates keep user data."
    }
    $KsProps = @{}
    foreach ($line in (Get-Content $KeystorePropsPath)) {
        if ($line -match '^\s*([^#=]+?)\s*=\s*(.*)$') {
            $KsProps[$Matches[1].Trim()] = $Matches[2].Trim()
        }
    }
    if ([string]::IsNullOrWhiteSpace($KsProps["storeFile"])) {
        throw "storeFile is missing in keystore\keystore.properties"
    }
    $StoreFilePath = Join-Path $RepoRoot $KsProps["storeFile"]
    if (-not (Test-Path $StoreFilePath)) {
        throw "Keystore file not found at $StoreFilePath"
    }

    # 5. Run unit tests + release APK build
    $GradleArgs = @()
    if ($Clean) { $GradleArgs += "clean" }
    $GradleArgs += @("testDebugUnitTest", "assembleRelease", "--console=plain")

    Write-Host "==> Running Gradle: .\gradlew.bat $($GradleArgs -join ' ')" -ForegroundColor Cyan
    & (Join-Path $RepoRoot "gradlew.bat") @GradleArgs
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle build failed with exit code $LASTEXITCODE"
    }

    $BuiltApk = Join-Path $RepoRoot "app\build\outputs\apk\release\app-release.apk"
    if (-not (Test-Path $BuiltApk)) {
        throw "Expected signed APK was not found at $BuiltApk"
    }

    # 6. Verify release certificate SHA-256 with apksigner
    $SdkDir = $null
    if ($Props.ContainsKey("sdk.dir")) {
        $SdkDir = $Props["sdk.dir"] -replace '\\:', ':' -replace '\\\\', '\'
    }
    if ([string]::IsNullOrWhiteSpace($SdkDir) -or (-not (Test-Path $SdkDir))) {
        $SdkDir = Join-Path $env:LOCALAPPDATA "Android\Sdk"
    }
    $BuildToolsRoot = Join-Path $SdkDir "build-tools"
    $ApkSigner = Get-ChildItem $BuildToolsRoot -Directory -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending |
        ForEach-Object { Join-Path $_.FullName "apksigner.bat" } |
        Where-Object { Test-Path $_ } |
        Select-Object -First 1

    if (-not $ApkSigner) {
        throw "Could not find apksigner.bat under $BuildToolsRoot"
    }

    Write-Host "==> Verifying APK signature..." -ForegroundColor Cyan
    $CertOutput = & $ApkSigner verify --print-certs --verbose $BuiltApk 2>&1 | Out-String
    if ($LASTEXITCODE -ne 0) {
        throw "apksigner verification failed:`n$CertOutput"
    }
    if ($CertOutput -notmatch [regex]::Escape($ExpectedSha256)) {
        throw "APK certificate SHA-256 does not match the v1.0 release key ($ExpectedSha256)! Output:`n$CertOutput"
    }

    # 7. Copy to release/PlantBuddy-v<versionName>.apk
    New-Item -ItemType Directory -Force $ReleaseDir | Out-Null
    Copy-Item -Force $BuiltApk $TargetApk
    $ApkInfo = Get-Item $TargetApk
    $SizeMb = [math]::Round($ApkInfo.Length / 1MB, 2)

    Write-Host ""
    Write-Host "==========================================================" -ForegroundColor Green
    Write-Host " SUCCESS: Signed PlantBuddy APK is ready!" -ForegroundColor Green
    Write-Host " File:        $($ApkInfo.FullName)" -ForegroundColor White
    Write-Host " Version:     v$VersionName (versionCode $VersionCode)" -ForegroundColor White
    Write-Host " Size:        $SizeMb MB ($($ApkInfo.Length) bytes)" -ForegroundColor White
    Write-Host " Cert SHA256: $ExpectedSha256 (verified)" -ForegroundColor White
    Write-Host " Upload to:   https://github.com/MondragonCid/PlantBuddy/releases/new" -ForegroundColor Cyan
    Write-Host "==========================================================" -ForegroundColor Green

    if ($OpenFolder) {
        Start-Process explorer.exe -ArgumentList "/select,`"$($ApkInfo.FullName)`""
    }
} finally {
    Pop-Location
}
