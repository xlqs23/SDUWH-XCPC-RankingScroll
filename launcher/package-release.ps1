<#
.SYNOPSIS
按明确白名单打包 Windows 便携版本，不包含任何本机比赛数据或运行状态。
.EXAMPLE
powershell -ExecutionPolicy Bypass -File .\launcher\package-release.ps1 -Version 1.0.0
#>
[CmdletBinding()]
param(
    [ValidatePattern('^[0-9]+\.[0-9]+\.[0-9]+(?:-[A-Za-z0-9.-]+)?$')]
    [string]$Version = '1.0.0',
    [switch]$Force
)

$ErrorActionPreference = 'Stop'
$projectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$dist = Join-Path $projectRoot 'dist'
$fileName = "SDUWH-XCPC-RankingScroll-v$Version-windows-x64.zip"
$output = Join-Path $dist $fileName
$temp = Join-Path $dist ($fileName + '.' + [Guid]::NewGuid().ToString('N') + '.tmp')

# List files individually. Do not replace this list with a recursive directory copy.
# A later local XML, screenshot, profile, log, cache, or private attachment must never
# become part of a public release merely because it was placed beside the program.
$allowlist = @(
    'XCPC滚榜助手.exe',
    'launcher/xcpc-launcher.jar',
    'launcher/compatibility.jar',
    'README.md',
    '滚榜助手使用说明.md',
    'LICENSE',
    'THIRD_PARTY_NOTICES.md',
    'examples/demo-contest.xml',
    'resolver-2.7.1470/LICENSE',
    'resolver-2.7.1470/README.pdf',
    'resolver-2.7.1470/resolver.bat',
    'resolver-2.7.1470/resolver.sh',
    'resolver-2.7.1470/awards.bat',
    'resolver-2.7.1470/awards.sh',
    'resolver-2.7.1470/lib/VERSION',
    'resolver-2.7.1470/lib/contestModel.jar',
    'resolver-2.7.1470/lib/jna-jpms-5.19.1.jar',
    'resolver-2.7.1470/lib/jna-platform-jpms-5.19.1.jar',
    'resolver-2.7.1470/lib/jsvg-2.1.0.jar',
    'resolver-2.7.1470/lib/presentations.jar',
    'resolver-2.7.1470/lib/presentCore.jar',
    'resolver-2.7.1470/lib/qrcodegen-1.8.0.jar',
    'resolver-2.7.1470/lib/resolver.jar',
    'resolver-2.7.1470/lib/sentry-opentelemetry-agent-8.12.0.jar',
    'resolver-2.7.1470/lib/snakeyaml-2.6.jar',
    'resolver-2.7.1470/lib/swt-cocoa-macosx-aarch64.jar',
    'resolver-2.7.1470/lib/swt-cocoa-macosx-x86_64.jar',
    'resolver-2.7.1470/lib/swt-gtk-linux-x86_64.jar',
    'resolver-2.7.1470/lib/swt-win32-win32-x86_64.jar',
    'resolver-2.7.1470/lib/swtLauncher.jar',
    'resolver-2.7.1470/lib/tyrus-standalone-client-2.2.2.jar',
    'resolver-2.7.1470/lib/vlcj-4.12.1.jar',
    'resolver-2.7.1470/lib/vlcj-natives-4.12.0.jar'
)

$missing = @($allowlist | Where-Object { -not (Test-Path -LiteralPath (Join-Path $projectRoot $_) -PathType Leaf) })
if ($missing.Count -gt 0) { throw ("发布文件不完整：`n" + ($missing -join "`n")) }
if ((Test-Path -LiteralPath $output) -and -not $Force) { throw "发布包已存在；如需替换，请加 -Force：$output" }
if ([IO.File]::ReadAllText((Join-Path $projectRoot 'README.md')).Contains('REPO_OWNER')) {
    throw '请先将 README.md 中的 REPO_OWNER 替换为实际 GitHub 用户或组织名。'
}

Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
New-Item -ItemType Directory -Path $dist -Force | Out-Null
try {
    $stream = [IO.File]::Open($temp, [IO.FileMode]::CreateNew, [IO.FileAccess]::ReadWrite, [IO.FileShare]::None)
    $archive = New-Object IO.Compression.ZipArchive($stream, [IO.Compression.ZipArchiveMode]::Create, $false, [Text.Encoding]::UTF8)
    try {
        foreach ($relative in $allowlist) {
            $source = [IO.Path]::GetFullPath((Join-Path $projectRoot $relative))
            if (-not $source.StartsWith($projectRoot + [IO.Path]::DirectorySeparatorChar, [StringComparison]::OrdinalIgnoreCase)) {
                throw "白名单路径越界：$relative"
            }
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive, $source, $relative, [IO.Compression.CompressionLevel]::Optimal) | Out-Null
        }
    } finally { $archive.Dispose(); $stream.Dispose() }

    # Validate archive paths and exact membership before publishing it.
    $check = [IO.Compression.ZipFile]::OpenRead($temp)
    try {
        $actual = @($check.Entries | ForEach-Object { $_.FullName })
        if ($actual.Count -ne $allowlist.Count -or @(Compare-Object $allowlist $actual).Count -ne 0) {
            throw '发布包成员与白名单不一致，已停止发布。'
        }
        if (@($actual | Where-Object { $_ -match '(^/|(^|/)\.\.(/|$)|^[A-Za-z]:|\\)' }).Count -gt 0) {
            throw '发布包含有绝对路径或不规范路径，已停止发布。'
        }
    } finally { $check.Dispose() }

    Move-Item -LiteralPath $temp -Destination $output -Force
    $hash = (Get-FileHash -LiteralPath $output -Algorithm SHA256).Hash.ToLowerInvariant()
    [IO.File]::WriteAllText($output + '.sha256', "$hash  $fileName`n", (New-Object Text.UTF8Encoding($false)))
    Write-Output "发布包：$output"
    Write-Output "文件数：$($allowlist.Count)"
    Write-Output "SHA-256：$hash"
} finally {
    if (Test-Path -LiteralPath $temp) { Remove-Item -LiteralPath $temp -Force }
}
