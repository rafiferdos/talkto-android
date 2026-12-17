# Bangla accuracy eval (0.7 P10): CER/WER/RTF per model on FLEURS bn_in test. Audio and models stay in -Work (outside the repo).
# usage: pwsh scripts\eval-bangla.ps1 -Work <dir> [-Clips 150] [-Models 'a,b'] [-Threads 4] [-Table] [-StreamOption 'max_tokens_per_second=30' -Tag tps30]
# Models come from SherpaPacks.kt (same revision and SHA-256 as the app); a candidate that is not in the app yet goes in scripts\bangla-candidates.json (same fields).
param([Parameter(Mandatory)][string]$Work, [int]$Clips = 150, [string]$Models = '', [int]$Threads = 4, [switch]$Table, [string[]]$StreamOption = @(), [string]$Tag = '', [ValidateSet('bn','en')][string]$Lang = 'bn', [string]$Chunks = '')
$ErrorActionPreference = 'Stop'
$venv = Join-Path $Work 'venv'
if (-not (Test-Path "$venv\Scripts\python.exe")) {
    python -m venv $venv
    & "$venv\Scripts\python.exe" -I -m pip install -q sherpa-onnx==2.0.4 jiwer numpy
}
$a = @('--work', (Join-Path $Work 'data'), '--clips', $Clips, '--threads', $Threads, '--lang', $Lang)
if ($Chunks) { $a += @('--chunks', $Chunks) }
if ($Models) { $a += @('--models', $Models) }
if ($Table) { $a += '--table' }
foreach ($o in $StreamOption) { $a += @('--stream-option', $o) }
if ($Tag) { $a += @('--tag', $Tag) }
& "$venv\Scripts\python.exe" -I (Join-Path $PSScriptRoot 'eval-bangla.py') @a
