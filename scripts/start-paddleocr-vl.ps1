# Lance le modele PaddleOCR-VL (Baidu) en local avec llama-server (llama.cpp), pour ocr-service.
# Ecoute uniquement sur 127.0.0.1 : aucune image ne sort du poste.
#
# Utilisation (depuis la racine du projet) :
#   .\scripts\start-paddleocr-vl.ps1
#   .\scripts\start-paddleocr-vl.ps1 -LlamaServer "D:\llama.cpp\llama-server.exe" -Port 8090
param(
    [string]$LlamaServer = "$env:USERPROFILE\tools\llama.cpp\llama-server.exe",
    [string]$Modeles = (Join-Path $PSScriptRoot '..\models\paddleocr-vl'),
    [int]$Port = 8090
)

$modele = Join-Path $Modeles 'PaddleOCR-VL-1.6-GGUF.gguf'
$mmproj = Join-Path $Modeles 'PaddleOCR-VL-1.6-GGUF-mmproj.gguf'
foreach ($f in @($LlamaServer, $modele, $mmproj)) {
    if (-not (Test-Path $f)) { Write-Error "Introuvable : $f (voir README, section PaddleOCR-VL)"; exit 1 }
}

# -np 4 : 4 lignes lues en parallele (LecteurRectoVl.EN_PARALLELE) ; -ngl 99 : tout sur le GPU s'il y en a un
& $LlamaServer -m $modele --mmproj $mmproj --host 127.0.0.1 --port $Port --temp 0 -ngl 99 -np 4 -c 8192
