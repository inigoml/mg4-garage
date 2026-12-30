# Builds, tests and signs the APK. Needs a JDK 11+ and the Android SDK (platforms\android-28 and build-tools).
param([Parameter(Mandatory)][string]$Sdk)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$bt = (Get-ChildItem "$Sdk\build-tools" -Directory | Sort-Object { [version]$_.Name } | Select-Object -Last 1).FullName
$androidJar = "$Sdk\platforms\android-28\android.jar"
# Short folder: long Windows paths break some of the tools.
$tmp = Join-Path $env:TEMP 'garage-mg4-build'
if (Test-Path $tmp) { Remove-Item $tmp -Recurse -Force }
New-Item -ItemType Directory "$tmp\classes", "$tmp\tests", "$tmp\dex", "$tmp\gen" | Out-Null

function Invoke-Step([string]$Name, [scriptblock]$Command) {
    & $Command
    if ($LASTEXITCODE -ne 0) { throw "Failed: $Name" }
}

$src = "$root\src\io\github\inigoml\mg4garage"
Invoke-Step 'compile tests' { javac -encoding UTF-8 --release 11 -d "$tmp\tests" "$src\Rules.java" "$src\HaClient.java" "$src\HaAuth.java" "$src\Update.java" "$root\test\io\github\inigoml\mg4garage\Tests.java" }
Invoke-Step 'tests' { java '-Dstdout.encoding=UTF-8' -cp "$tmp\tests" io.github.inigoml.mg4garage.Tests "$root\res" }

Invoke-Step 'icon' { java "$root\tools\IconGenerator.java" "$root\res" }
Invoke-Step 'resources' { & "$bt\aapt2.exe" compile --dir "$root\res" -o "$tmp\res.zip" }
Invoke-Step 'link' { & "$bt\aapt2.exe" link -I $androidJar --manifest "$root\AndroidManifest.xml" --java "$tmp\gen" -o "$tmp\base.apk" "$tmp\res.zip" }
$sources = @((Get-ChildItem $src -Filter *.java).FullName) + @((Get-ChildItem "$tmp\gen" -Recurse -Filter *.java).FullName)
Invoke-Step 'compile' { javac -encoding UTF-8 -source 8 -target 8 '-Xlint:-options' '-Xlint:deprecation' -bootclasspath "$androidJar;$bt\core-lambda-stubs.jar" -d "$tmp\classes" $sources }
$classes = (Get-ChildItem "$tmp\classes" -Recurse -Filter *.class).FullName
Invoke-Step 'dex' { & "$bt\d8.bat" --release --lib $androidJar --min-api 24 --output "$tmp\dex" $classes }
Invoke-Step 'package' { jar --update --file "$tmp\base.apk" -C "$tmp\dex" classes.dex }
Invoke-Step 'align' { & "$bt\zipalign.exe" -f 4 "$tmp\base.apk" "$tmp\aligned.apk" }

# The same signature lets the app be updated without uninstalling it.
$signing = "$root\signing"
if (-not (Test-Path "$signing\garage.jks")) {
    New-Item -ItemType Directory -Force $signing | Out-Null
    $bytes = New-Object byte[] 24
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    [IO.File]::WriteAllText("$signing\password.txt", ([BitConverter]::ToString($bytes) -replace '-', ''))
    Invoke-Step 'create signature' { keytool -genkeypair -keystore "$signing\garage.jks" -storepass:file "$signing\password.txt" -alias garage -keyalg RSA -keysize 3072 -validity 10950 -dname 'CN=Garage MG4' }
}
# The store holds a single key, so its alias is not passed.
Invoke-Step 'sign' { & "$bt\apksigner.bat" sign --v1-signing-enabled true --ks "$signing\garage.jks" --ks-pass "file:$signing\password.txt" --out "$root\garage.apk" "$tmp\aligned.apk" }
Remove-Item "$root\garage.apk.idsig" -ErrorAction SilentlyContinue
Invoke-Step 'verify signature' { & "$bt\apksigner.bat" verify --verbose --print-certs "$root\garage.apk" }
Get-Item "$root\garage.apk" | Select-Object FullName, Length
