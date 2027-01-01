param([switch]$Verify)
$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)
function Invoke-Checked {
    param([string]$Command, [string[]]$Arguments)
    & $Command @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Command failed (exit $LASTEXITCODE)." }
}
try {
    $java = 'java'
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
        $java = Join-Path $env:JAVA_HOME 'bin\java.exe'
    }
    $compiler = Get-Command javac -ErrorAction SilentlyContinue
    $jarTool = Get-Command jar -ErrorAction SilentlyContinue
    if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\javac.exe'))) {
        $compiler = Get-Command (Join-Path $env:JAVA_HOME 'bin\javac.exe')
        $jarTool = Get-Command (Join-Path $env:JAVA_HOME 'bin\jar.exe')
    }
    $target = Join-Path (Get-Location) 'target'
    New-Item -ItemType Directory -Force $target | Out-Null
    $work = Join-Path $target ('build-' + [Guid]::NewGuid().ToString('N'))
    $classes = Join-Path $work 'classes'
    New-Item -ItemType Directory -Force $classes | Out-Null
    $sources = @(Get-ChildItem src\main\java -Recurse -Filter '*.java' | ForEach-Object FullName)
    if ($sources.Count -eq 0) { throw 'No source files found.' }
    $flags = @('--release','21','-encoding','UTF-8','-Xlint:all','-Werror','-d',$classes) + $sources
    if ($compiler) { Invoke-Checked $compiler.Source $flags }
    else { Invoke-Checked $java (@('-m','jdk.compiler/com.sun.tools.javac.Main') + $flags) }
    if ($Verify) {
        $tests = Join-Path (Get-Location) 'src\test\java\turing\RegressionSuite.java'
        $testFlags = @('--release','21','-encoding','UTF-8','-Xlint:all','-Werror','-cp',$classes,'-d',$classes,$tests)
        if ($compiler) { Invoke-Checked $compiler.Source $testFlags }
        else { Invoke-Checked $java (@('-m','jdk.compiler/com.sun.tools.javac.Main') + $testFlags) }
        Invoke-Checked $java @('-cp',$classes,'turing.RegressionSuite')
        # Do not distribute test classes in the release JAR.
        Get-ChildItem (Join-Path $classes 'turing') -Filter 'RegressionSuite*.class' | Remove-Item -Force
    }
    Copy-Item src\main\resources\lab -Recurse -Destination $classes
    $newJar = Join-Path $work 'engine.jar'
    $jarFlags = @('--create','--file',$newJar,'--main-class','turing.Main','-C',$classes,'.')
    if ($jarTool) { Invoke-Checked $jarTool.Source $jarFlags }
    else { Invoke-Checked $java (@('-m','jdk.jartool/sun.tools.jar.Main') + $jarFlags) }
    Invoke-Checked $java @('-jar',$newJar,'examples/increment.tm','1011','100')
    Copy-Item $newJar (Join-Path $target 'engine.jar') -Force
    Write-Host 'BUILD SUCCESS - target/engine.jar' -ForegroundColor Green
} catch {
    Write-Host "BUILD FAILED: $_" -ForegroundColor Red
    Write-Host 'Install JDK 21 or download the portable Windows release.'
    exit 1
} finally {
    if ($work -and (Test-Path $work)) { Remove-Item -LiteralPath $work -Recurse -Force }
}
