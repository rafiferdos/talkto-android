# Runs the task-extraction prompt through the models in a local Ollama over the 40 utterances in core/model/src/test/resources/tasks
# (the same prompt, checks and fallback the app uses) and writes docs/results/tasks-eval.md.
# Models: the cleanup-catalogue models that Ollama has (ids in Cleanup.kt), or the ones named in -Models, e.g. -Models 'qwen3:0.6b,gemma3:1b'.
param([string]$Models = '', [string]$Url = 'http://localhost:11434')
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$ollama = (Get-Command ollama -ErrorAction SilentlyContinue).Source
if (-not $ollama) { $ollama = Join-Path $env:LOCALAPPDATA 'Programs\Ollama\ollama.exe' }
if (-not (Test-Path $ollama)) { Write-Host 'Ollama is not installed: the model eval was not run.'; exit 2 }
$have = (& $ollama list | Select-Object -Skip 1 | ForEach-Object { ($_ -split '\s+')[0] }) | Where-Object { $_ }
if (-not $Models) {
    $catalogue = [regex]::Matches((Get-Content (Join-Path $root 'core/model/src/main/kotlin/app/talkto/model/Cleanup.kt') -Raw), 'CleanupModel\("([^"]+)"') | ForEach-Object { $_.Groups[1].Value }
    $Models = ($catalogue | Where-Object { $have -contains $_ }) -join ','
}
if (-not $Models) { Write-Host 'No catalogue model is in Ollama: the model eval was not run. Pass -Models.'; exit 2 }
$env:TALKTO_EVAL_URL = $Url
$env:TALKTO_EVAL_MODELS = $Models
$env:TALKTO_EVAL_OUT = Join-Path $root 'docs/results/tasks-eval.md'
Push-Location $root
try { & .\gradlew.bat :core:model:cleanTest :core:model:test --tests 'app.talkto.model.TaskEvalLlmTest' -i } finally { Pop-Location }
Write-Host "Wrote $env:TALKTO_EVAL_OUT for: $Models"
