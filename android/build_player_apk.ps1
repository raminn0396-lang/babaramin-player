param(
    [string]$OutApk = "d:\ramin ai\app subtitle\BabaRamin_MoviePlayer.apk",
    [string]$KeystorePath = $(if ($env:PLAYER_KEYSTORE_PATH) { $env:PLAYER_KEYSTORE_PATH } else { "d:\ramin ai\app subtitle\keystore\player_release.keystore" }),
    [string]$KeystorePass = $env:PLAYER_KEYSTORE_PASS,
    [string]$KeyAlias = $(if ($env:PLAYER_KEY_ALIAS) { $env:PLAYER_KEY_ALIAS } else { "babaramin_player" })
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$sharedAssets = "d:\ramin ai\app subtitle\babaramin-sub-global\assets"
$sharedLibs = "d:\ramin ai\app subtitle\babaramin-sub-global\lib"
$sdk = 'C:\Android\Sdk'
$bt = "$sdk\build-tools\35.0.0"
$androidJar = "$sdk\platforms\android-35\android.jar"

$jdk = Get-ChildItem 'C:\Program Files\Microsoft' -Directory -Filter 'jdk-17*' | Select-Object -First 1
if (-not $jdk) { throw "JDK 17 not found" }
$env:JAVA_HOME = $jdk.FullName
$env:PATH = "$($jdk.FullName)\bin;$bt;$env:PATH"

$buildDir = Join-Path $root "build_out"
if (Test-Path $buildDir) { Remove-Item -Recurse -Force $buildDir }
New-Item -ItemType Directory -Force -Path "$buildDir\res_compiled", "$buildDir\gen", "$buildDir\classes", "$buildDir\dex", "$buildDir\assets\fonts", "$buildDir\assets\tt" | Out-Null

# Stage offline TinyASR (en-es-it-pt + VAD) + TinyTranslate (core + en + fa) + Estedad UI fonts
Copy-Item "$sharedAssets\en-es-it-pt.tzf.gz" "$buildDir\assets\" -Force
Copy-Item "$sharedAssets\silero_vad.onnx.gz" "$buildDir\assets\" -Force
Copy-Item "$sharedAssets\fonts\Estedad-Bold.ttf" "$buildDir\assets\fonts\" -Force
Copy-Item "$sharedAssets\fonts\Estedad-Medium.ttf" "$buildDir\assets\fonts\" -Force

$ttModels = "d:\ramin ai\app subtitle\tinytranslate\models"
Copy-Item "$ttModels\core.ttpack.gz" "$buildDir\assets\tt_core.ttpack.gz" -Force
Copy-Item "$ttModels\en.ttpack.gz" "$buildDir\assets\tt_en.ttpack.gz" -Force
Copy-Item "$ttModels\en_in.ttpack.gz" "$buildDir\assets\tt_en_in.ttpack.gz" -Force
Copy-Item "$ttModels\fa.ttpack.gz" "$buildDir\assets\tt_fa.ttpack.gz" -Force
Copy-Item "$ttModels\fa_out.ttpack.gz" "$buildDir\assets\tt_fa_out.ttpack.gz" -Force

Write-Host "[1/6] aapt2 compile resources..."
& "$bt\aapt2.exe" compile --dir "$root\res" -o "$buildDir\res_compiled\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "[2/6] aapt2 link manifest (com.babaramin.player), resources & assets..."
$unalignedApk = "$buildDir\player_unaligned.apk"
& "$bt\aapt2.exe" link `
    -I $androidJar `
    --manifest "$root\AndroidManifest.xml" `
    -A "$buildDir\assets" `
    -0 .gz -0 .ttf `
    --java "$buildDir\gen" `
    -o $unalignedApk `
    "$buildDir\res_compiled\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "[3/6] javac compile Java sources..."
$javaFiles = @(Get-ChildItem -Recurse -Filter "*.java" "$root\src", "$buildDir\gen" | ForEach-Object { $_.FullName })
& javac -source 11 -target 11 -encoding UTF-8 -cp $androidJar -d "$buildDir\classes" @javaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "[4/6] d8 convert classes to DEX..."
$classFiles = @(Get-ChildItem -Recurse -Filter "*.class" "$buildDir\classes" | ForEach-Object { $_.FullName })
& "$bt\d8.bat" --min-api 26 --lib $androidJar --output "$buildDir\dex" @classFiles
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "[5/6] Packaging classes.dex and libtinyasr_jni.so into APK..."
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($unalignedApk, [System.IO.Compression.ZipArchiveMode]::Update)
try {
    [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
        $zip, "$buildDir\dex\classes.dex", "classes.dex", [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null

    Get-ChildItem -Recurse -File $sharedLibs | ForEach-Object {
        $rel = "lib/" + $_.FullName.Substring($sharedLibs.Length + 1).Replace('\', '/')
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
            $zip, $_.FullName, $rel, [System.IO.Compression.CompressionLevel]::NoCompression) | Out-Null
    }
    $playerLibs = Join-Path $root "lib"
    if (Test-Path $playerLibs) {
        Get-ChildItem -Recurse -File $playerLibs | ForEach-Object {
            $rel = "lib/" + $_.FullName.Substring($playerLibs.Length + 1).Replace('\', '/')
            [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                $zip, $_.FullName, $rel, [System.IO.Compression.CompressionLevel]::NoCompression) | Out-Null
        }
    }
} finally {
    $zip.Dispose()
}

Write-Host "[6/6] zipalign & apksigner..."
$alignedApk = "$buildDir\player_aligned.apk"
& "$bt\zipalign.exe" -f -p 4 $unalignedApk $alignedApk
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

$keystore = $KeystorePath
$ksPass = $KeystorePass
$ksAlias = $KeyAlias
if (-not $ksPass) {
    $keystore = Join-Path $buildDir "debug.keystore"
    $ksPass = "android"
    $ksAlias = "androiddebugkey"
}
if (-not (Test-Path $keystore)) {
    New-Item -ItemType Directory -Force -Path (Split-Path $keystore -Parent) | Out-Null
    & keytool -genkeypair -v -keystore $keystore -storepass $ksPass `
        -alias $ksAlias -keypass $ksPass -keyalg RSA -keysize 2048 -validity 10000 `
        -dname "CN=BabaRamin Player, O=BabaRamin, C=IR"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}

& "$bt\apksigner.bat" sign `
    --ks $keystore `
    --ks-pass "pass:$ksPass" `
    --ks-key-alias $ksAlias `
    --key-pass "pass:$ksPass" `
    --out $OutApk `
    $alignedApk
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

& "$bt\apksigner.bat" verify --verbose $OutApk | Select-Object -First 8
Write-Host "BUILD SUCCESS: $OutApk ($((Get-Item $OutApk).Length) bytes)"
