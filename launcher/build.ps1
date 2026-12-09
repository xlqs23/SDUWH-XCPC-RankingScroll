<#
.SYNOPSIS
重建滚榜助手、打星兼容包和 Windows 启动入口；运行前请关闭助手与滚榜窗口。
.EXAMPLE
powershell -ExecutionPolicy Bypass -File .\launcher\build.ps1
.EXAMPLE
powershell -ExecutionPolicy Bypass -File .\launcher\build.ps1 -JavaHome '你的JDK安装目录' -Test
.EXAMPLE
powershell -ExecutionPolicy Bypass -File .\launcher\build.ps1 -Test -StageOnly
.NOTES
-Test 默认使用仓库内匿名演示 XML，不需要个人比赛文件。
-StageOnly 仅编译和测试，结果保存在 build/run-*，不替换现有程序。
#>
[CmdletBinding()]
param(
    [string]$JavaHome,
    [switch]$Test,
    [switch]$StageOnly,
    [string]$SampleXml
)

$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$launcherRoot = $PSScriptRoot
if (-not $SampleXml) { $SampleXml = Join-Path $PSScriptRoot '..\examples\demo-contest.xml' }

function Find-BuildJdk {
    $candidates = New-Object 'System.Collections.Generic.List[string]'
    if ($JavaHome) { $candidates.Add($JavaHome) }
    if ($env:JAVA_HOME) { $candidates.Add($env:JAVA_HOME) }
    $check = Join-Path $launcherRoot 'logs\native-check.txt'
    if (Test-Path -LiteralPath $check) {
        $javawPath = [IO.File]::ReadAllText($check).Trim()
        if ($javawPath) { $candidates.Add((Split-Path -Parent (Split-Path -Parent $javawPath))) }
    }
    foreach ($programFilesRoot in @($env:ProgramFiles, $env:ProgramW6432)) {
        if (-not $programFilesRoot) { continue }
        foreach ($family in @('Java', 'Eclipse Adoptium', 'Microsoft', 'Amazon Corretto', 'BellSoft', 'Zulu')) {
            $folder = Join-Path $programFilesRoot $family
            if (Test-Path -LiteralPath $folder -PathType Container) {
                $candidates.Add($folder)
                Get-ChildItem -LiteralPath $folder -Directory | ForEach-Object { $candidates.Add($_.FullName) }
            }
        }
    }
    $command = Get-Command javac.exe -ErrorAction SilentlyContinue
    if ($command -and $command.Source -notlike '*Oracle\Java\javapath*') {
        $candidates.Add((Split-Path -Parent (Split-Path -Parent $command.Source)))
    }
    foreach ($candidate in ($candidates | Select-Object -Unique)) {
        $release = Join-Path $candidate 'release'
        if (-not (Test-Path -LiteralPath $release)) { continue }
        $version = [regex]::Match([IO.File]::ReadAllText($release), 'JAVA_VERSION="([0-9]+)')
        if (-not $version.Success -or [int]$version.Groups[1].Value -lt 17) { continue }
        if ((Test-Path -LiteralPath (Join-Path $candidate 'bin\javac.exe')) -and
            (Test-Path -LiteralPath (Join-Path $candidate 'bin\java.exe')) -and
            (Test-Path -LiteralPath (Join-Path $candidate 'bin\jar.exe'))) {
            return [IO.Path]::GetFullPath($candidate)
        }
    }
    throw '未找到 JDK 17+。请用 -JavaHome 指定 JDK 安装目录（不是 bin 目录）。'
}

$buildJdk = Find-BuildJdk
$javac = Join-Path $buildJdk 'bin\javac.exe'
$java = Join-Path $buildJdk 'bin\java.exe'
$jar = Join-Path $buildJdk 'bin\jar.exe'
$libraries = Join-Path $projectRoot 'resolver-2.7.1470\lib\*'
$vendorPresentation = Join-Path $projectRoot 'resolver-2.7.1470\lib\presentations.jar'
if (-not (Test-Path -LiteralPath $vendorPresentation)) { throw '缺少原版 resolver-2.7.1470/lib/presentations.jar。' }

# Each build uses a fresh directory: no stale .class files and no recursive deletion.
$stage = Join-Path $launcherRoot ('build\run-' + (Get-Date -Format 'yyyyMMdd-HHmmss') + '-' + [Guid]::NewGuid().ToString('N').Substring(0,8))
$classes = Join-Path $stage 'classes'
$patchTool = Join-Path $stage 'patch-tool'
New-Item -ItemType Directory -Path $classes, $patchTool -Force | Out-Null
$stagedApp = Join-Path $stage 'xcpc-launcher.jar'
$stagedCompat = Join-Path $stage 'compatibility.jar'
$javaSources = @(Get-ChildItem -LiteralPath (Join-Path $launcherRoot 'src') -Recurse -File -Filter '*.java' | ForEach-Object { $_.FullName })
if ($javaSources.Count -eq 0) { throw '没有找到 Java 源文件。' }

Write-Output "使用 JDK：$buildJdk"
& $javac -encoding UTF-8 --release 17 -cp $libraries -d $classes @javaSources
if ($LASTEXITCODE -ne 0) { throw 'Java 主程序编译失败。' }
& $jar --create --file $stagedApp -C $classes .
if ($LASTEXITCODE -ne 0) { throw '主程序 JAR 打包失败。' }

$asmExports = @('--add-exports', 'java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED', '--add-exports', 'java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED')
& $javac @asmExports -encoding UTF-8 -d $patchTool (Join-Path $launcherRoot 'tools\PatchPresentation.java')
if ($LASTEXITCODE -ne 0) { throw '兼容包构建工具编译失败。' }
& $java @asmExports -cp $patchTool PatchPresentation $vendorPresentation $stagedCompat
if ($LASTEXITCODE -ne 0) { throw '兼容包生成失败；原版 Resolver 文件版本可能不匹配。' }

if ($Test) {
    if (-not (Test-Path -LiteralPath $SampleXml -PathType Leaf)) { throw '未找到演示 XML，请还原 examples/demo-contest.xml 或用 -SampleXml 指定演示文件。' }
    $samplePath = [IO.Path]::GetFullPath($SampleXml)
    $testSources = @('PortableBackendTest.java', 'BackendTest.java', 'StepOptionsTest.java', 'SingleStepPatchTest.java', 'ResolverFontTest.java', 'SplashBrandingTest.java') | ForEach-Object { Join-Path $launcherRoot ('test\' + $_) }
    $testClasses = Join-Path $stage 'test-classes'
    $testOutput = Join-Path $stage 'test-output'
    New-Item -ItemType Directory -Path $testClasses -Force | Out-Null
    $testClassPath = "$stagedCompat;$stagedApp;$libraries"
    & $javac -encoding UTF-8 --release 17 -cp $testClassPath -d $testClasses @testSources
    if ($LASTEXITCODE -ne 0) { throw '回归测试编译失败。' }
    Push-Location $projectRoot
    try {
        & $java '-Djava.awt.headless=true' '-Dfile.encoding=UTF-8' -cp "$testClasses;$testClassPath" PortableBackendTest $samplePath $testOutput
        if ($LASTEXITCODE -ne 0) { throw '后端回归测试未通过，已停止发布构建结果。' }
        & $java '-Djava.awt.headless=true' '-Dfile.encoding=UTF-8' -cp "$testClasses;$testClassPath" xcpc.StepOptionsTest (Join-Path $testOutput 'all-star.ndjson')
        if ($LASTEXITCODE -ne 0) { throw '逐步揭晓配置测试未通过，已停止发布构建结果。' }
        & $java '-Djava.awt.headless=true' '-Dfile.encoding=UTF-8' -cp "$testClasses;$testClassPath" SingleStepPatchTest
        if ($LASTEXITCODE -ne 0) { throw '逐步揭晓兼容测试未通过，已停止发布构建结果。' }
        & $java '-Djava.awt.headless=true' '-Dfile.encoding=UTF-8' -cp "$testClasses;$testClassPath" xcpc.ResolverFontTest
        if ($LASTEXITCODE -ne 0) { throw '中文字体兼容测试未通过，已停止发布构建结果。' }
        & $java '-Djava.awt.headless=true' '-Dfile.encoding=UTF-8' -cp "$testClasses;$testClassPath" xcpc.SplashBrandingTest $samplePath $testOutput
        if ($LASTEXITCODE -ne 0) { throw '开场学校标识测试未通过，已停止发布构建结果。' }
    } finally { Pop-Location }
}

if ($StageOnly) {
    Write-Output "仅构建完成，现有程序未替换。构建目录：$stage"
    return
}

foreach ($process in (Get-Process -Name 'XCPC滚榜助手', javaw -ErrorAction SilentlyContinue)) {
    if ($process.ProcessName -eq 'XCPC滚榜助手' -or $process.MainWindowTitle -like '*XCPC 滚榜助手*') {
        throw '请先关闭滚榜助手和滚榜窗口，再重新构建。此次编译结果保留在 build/run-*，尚未替换现有程序。'
    }
}
& (Join-Path $launcherRoot 'native\build-native.ps1')
Copy-Item -LiteralPath $stagedApp -Destination (Join-Path $launcherRoot 'xcpc-launcher.jar') -Force
Copy-Item -LiteralPath $stagedCompat -Destination (Join-Path $launcherRoot 'compatibility.jar') -Force
Write-Output '构建完成。双击根目录的 XCPC滚榜助手.exe 即可使用。'
