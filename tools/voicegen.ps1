# 兜底语音片段生成入口（实际逻辑在 tools\voicegen.py：
# edge-tts 神经语音一次性合成 + ffmpeg 转码压缩）。
# 用法：powershell -ExecutionPolicy Bypass -File .\tools\voicegen.ps1
# 前提：python 可用且 pip install edge-tts；ffmpeg 在 .tools\ffmpeg\ffmpeg.exe。
$ErrorActionPreference = 'Stop'
python (Join-Path $PSScriptRoot 'voicegen.py')
