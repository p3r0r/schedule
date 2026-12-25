# Сборка TeachersSchedule.apk ручным тулчейном (aapt2 + javac + d8 + apksigner).
# Android-инструменты не любят не-ASCII пути, поэтому исходники копирую в ASCII-папку.
$ErrorActionPreference = 'Stop'

$outDir = $PSScriptRoot
$tools  = 'C:\Users\defu3\AppData\Local\Temp\opencode\android-tools'
$jdk    = Join-Path $tools 'jdk-17'
$sdk    = Join-Path $tools 'sdk'
$bt     = Join-Path $sdk 'build-tools\34.0.0'
$plat   = Join-Path $sdk 'platforms\android-34\android.jar'

$work = 'C:\Users\defu3\AppData\Local\Temp\opencode\teachers-build'
if (Test-Path $work) { Remove-Item -Recurse -Force $work }
New-Item -ItemType Directory -Force -Path $work | Out-Null
$app = Join-Path $work 'app'
Copy-Item -Recurse (Join-Path $outDir 'app') $app
$deps = Join-Path $work 'deps'
New-Item -ItemType Directory -Force -Path $deps | Out-Null

function Get-Dep([string]$name, [string]$url) {
    $path = Join-Path $deps $name
    if (-not (Test-Path $path)) {
        Write-Host "Downloading $name..."
        & curl.exe -sS -L --max-time 120 -o $path $url
        if ($LASTEXITCODE -ne 0) { throw "Download failed: $url" }
    }
    return $path
}

$pdfAar = Get-Dep 'pdfbox-android.aar' 'https://repo1.maven.org/maven2/com/tom-roush/pdfbox-android/2.0.27.0/pdfbox-android-2.0.27.0.aar'
$bcprov = Get-Dep 'bcprov-jdk15to18-1.72.jar' 'https://repo1.maven.org/maven2/org/bouncycastle/bcprov-jdk15to18/1.72/bcprov-jdk15to18-1.72.jar'
$bcpkix = Get-Dep 'bcpkix-jdk15to18-1.72.jar' 'https://repo1.maven.org/maven2/org/bouncycastle/bcpkix-jdk15to18/1.72/bcpkix-jdk15to18-1.72.jar'
$bcutil = Get-Dep 'bcutil-jdk15to18-1.72.jar' 'https://repo1.maven.org/maven2/org/bouncycastle/bcutil-jdk15to18/1.72/bcutil-jdk15to18-1.72.jar'

# В AAR лежат classes.jar и ресурсы PdfBox (шрифты/cmap) — их надо положить в assets.
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::OpenRead($pdfAar)
try {
    $classes = $zip.GetEntry('classes.jar')
    [System.IO.Compression.ZipFileExtensions]::ExtractToFile($classes, (Join-Path $deps 'pdfbox-android.jar'), $true)
    foreach ($entry in $zip.Entries) {
        if (-not $entry.FullName.StartsWith('assets/')) { continue }
        if ($entry.FullName.EndsWith('/')) { continue }
        $relative = $entry.FullName.Substring('assets/'.Length)
        $target = Join-Path (Join-Path $app 'assets') $relative
        $parent = Split-Path $target -Parent
        New-Item -ItemType Directory -Force -Path $parent | Out-Null
        [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $target, $true)
    }
} finally {
    $zip.Dispose()
}

$env:JAVA_HOME = $jdk
$env:PATH = "$jdk\bin;$env:PATH"

$build = Join-Path $work 'build'
New-Item -ItemType Directory -Force -Path $build | Out-Null
New-Item -ItemType Directory -Force -Path "$build\dex" | Out-Null
New-Item -ItemType Directory -Force -Path "$build\classes" | Out-Null
New-Item -ItemType Directory -Force -Path "$build\gen" | Out-Null

Write-Host '1/7 compiling resources...'
& "$bt\aapt2.exe" compile --dir "$app\res" -o "$build\res.zip"
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile failed' }

Write-Host '2/7 linking APK...'
& "$bt\aapt2.exe" link -o "$build\base.apk" -I $plat `
    --manifest "$app\AndroidManifest.xml" `
    -R "$build\res.zip" `
    --java "$build\gen" `
    --min-sdk-version 26 --target-sdk-version 34 `
    --version-code 3 --version-name '2.0.1' --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

Write-Host '3/7 compiling Java...'
$sources = Get-ChildItem -Recurse -Filter *.java "$app\java" | ForEach-Object { $_.FullName }
$sources += Get-ChildItem -Recurse -Filter R.java "$build\gen" | ForEach-Object { $_.FullName }
$cp = $plat + ';' + (Join-Path $deps 'pdfbox-android.jar') + ';' + $bcprov + ';' + $bcpkix + ';' + $bcutil
& "$jdk\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -nowarn -Xlint:-options `
    -bootclasspath $plat -cp $cp -d "$build\classes" $sources
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Write-Host '4/7 dexing...'
& "$jdk\bin\jar.exe" cf "$build\classes.jar" -C "$build\classes" .
if ($LASTEXITCODE -ne 0) { throw 'jar failed' }
& "$bt\d8.bat" --lib $plat --min-api 26 --output "$build\dex" `
    "$build\classes.jar" (Join-Path $deps 'pdfbox-android.jar') $bcprov $bcpkix $bcutil
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

Write-Host '5/7 packing assets and classes.dex...'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$apkPath = (Resolve-Path "$build\base.apk").Path
$zip = [System.IO.Compression.ZipFile]::Open($apkPath, 'Update')
try {
    $assetRoot = (Resolve-Path (Join-Path $app 'assets')).Path
    Get-ChildItem -Recurse -File $assetRoot | ForEach-Object {
        $relative = $_.FullName.Substring($assetRoot.Length + 1).Replace('\', '/')
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $_.FullName, 'assets/' + $relative) | Out-Null
    }
    Get-ChildItem "$build\dex\*.dex" | ForEach-Object {
        [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, $_.FullName, $_.Name) | Out-Null
    }
} finally {
    $zip.Dispose()
}

Write-Host '6/7 aligning...'
& "$bt\zipalign.exe" -f -p 4 "$build\base.apk" "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

Write-Host '7/7 signing...'
$ks = Join-Path $tools 'teachers-debug.keystore'
if (-not (Test-Path $ks)) {
    & "$jdk\bin\keytool.exe" -genkeypair -keystore $ks -storepass android -alias teachers `
        -keypass android -dname 'CN=Teachers Schedule Debug,O=Teachers Schedule,C=US' -keyalg RSA -keysize 2048 -validity 10000
}
$signed = Join-Path $work 'TeachersSchedule.apk'
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:android --key-pass pass:android --out $signed "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw 'apksigner failed' }
& "$bt\apksigner.bat" verify "$signed"
if ($LASTEXITCODE -ne 0) { throw 'apk verification failed' }

$dist = Join-Path (Split-Path $outDir -Parent) 'dist'
if (-not (Test-Path $dist)) { New-Item -ItemType Directory -Force -Path $dist | Out-Null }
Copy-Item $signed (Join-Path $outDir 'TeachersSchedule.apk') -Force
Copy-Item $signed (Join-Path $dist 'TeachersSchedule.apk') -Force
Copy-Item $signed (Join-Path (Split-Path $outDir -Parent) 'TeachersSchedule.apk') -Force

Write-Host ''
Write-Host 'APK ready:'
Get-Item (Join-Path $outDir 'TeachersSchedule.apk') | Select-Object Name, Length
