# Runs the task-extraction prompt through GGUF models on a PC llama-server over the 40 utterances in core/model/src/test/resources/tasks
# (the same prompt, checks and fallback the app uses) and writes docs/results/tasks-eval.md.
#   pwsh scripts\eval-tasks.ps1 -Server engine-build\llama-host\bin\llama-server.exe -Gguf engine-build\gguf
# Each GGUF in -Gguf (the catalogue names in Cleanup.kt) is served alone on port 8080, so only one model is in memory at a time.
param(
    [string]$Server = (Join-Path $PSScriptRoot '..\engine-build\llama-host\bin\llama-server.exe'),
    [string]$Gguf = (Join-Path $PSScriptRoot '..\engine-build\gguf'),
    [int]$Port = 8080
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$out = Join-Path $root 'docs\results\tasks-eval.md'
$work = Join-Path $root 'engine-build\eval'
New-Item -ItemType Directory -Force $work | Out-Null
if (-not (Test-Path $Server)) { Write-Host "llama-server not found at ${Server}: the eval was not run."; exit 2 }

$files = Get-ChildItem $Gguf -Filter *.gguf
$env:LLAMA_ARG_CHAT_TEMPLATE_KWARGS = '{"enable_thinking":false}'
$parts = @()
foreach ($f in $files) {
    $name = $f.BaseName
    $log = Join-Path $work "$name.log"
    $srv = Start-Process -FilePath $Server -ArgumentList '-m', $f.FullName, '--port', "$Port", '-c', '4096', '--jinja' -PassThru -WindowStyle Hidden -RedirectStandardOutput $log -RedirectStandardError "$log.err"
    try {
        $ok = $false
        for ($i = 0; $i -lt 120 -and -not $ok; $i++) {
            try { $ok = (Invoke-RestMethod "http://127.0.0.1:$Port/health" -TimeoutSec 3).status -eq 'ok' } catch { Start-Sleep -Seconds 3 }
        }
        if (-not $ok) { Write-Host "$name did not load: see $log.err"; continue }
        $env:TALKTO_EVAL_URL = "http://127.0.0.1:$Port/v1"
        $env:TALKTO_EVAL_MODELS = $name
        $env:TALKTO_EVAL_OUT = Join-Path $work "$name.md"
        Push-Location $root
        try { & .\gradlew.bat :core:model:cleanTest :core:model:test --tests 'app.talkto.model.TaskEvalLlmTest' --no-build-cache --console=plain | Out-Null } finally { Pop-Location }
        if ($LASTEXITCODE -ne 0) { Write-Host "${name}: the eval run failed" }
        $parts += (Get-Content $env:TALKTO_EVAL_OUT -Raw)
    } finally {
        Stop-Process -Id $srv.Id -Force -ErrorAction SilentlyContinue
        Start-Sleep -Seconds 2
    }
}
if ($parts.Count -eq 0) { Write-Host 'No model ran: docs\results\tasks-eval.md was not written.'; exit 2 }
$lines = @()
$head = ($parts[0] -split "`n")
$lines += $head | Select-Object -First ([array]::IndexOf($head, ($head | Where-Object { $_ -match '^\|---' } | Select-Object -First 1)) + 1)
$lines += ($parts[0] -split "`n") | Where-Object { $_ -match '^\| plain reader' }
$lines += $parts | ForEach-Object { ($_ -split "`n") | Where-Object { $_ -match '^\| ' -and $_ -notmatch '^\| (Reader|---)' -and $_ -notmatch '^\| plain reader' } }
$lines += $parts | ForEach-Object { $t = $_ -split "`n"; $i = [array]::FindIndex($t, [Predicate[string]]{ param($x) $x -like '## *' }); if ($i -ge 0) { '' ; $t[$i..($t.Length - 1)] } }
New-Item -ItemType Directory -Force (Split-Path $out) | Out-Null
$lines | Out-File -FilePath $out -Encoding utf8
Write-Host "Wrote $out for: $($files.BaseName -join ', ')"
