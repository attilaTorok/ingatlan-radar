# Creates an "Ingatlan Radar" shortcut on the desktop that runs start-ingatlan-radar.bat.
# Usage (from the repo root):  powershell -ExecutionPolicy Bypass -File launcher\create-desktop-shortcut.ps1

$ErrorActionPreference = 'Stop'
$repo     = Split-Path -Parent $PSScriptRoot
$launcher = Join-Path $repo 'start-ingatlan-radar.bat'
$icon     = Join-Path $PSScriptRoot 'ingatlan-radar.ico'

if (-not (Test-Path $icon)) {
    # Render the house emoji into a PNG and wrap it in a single-image .ico (PNG-compressed icons are valid since Vista).
    Add-Type -AssemblyName System.Drawing
    $size = 256
    $bmp  = New-Object System.Drawing.Bitmap $size, $size
    $g    = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode     = 'AntiAlias'
    $g.TextRenderingHint = 'AntiAliasGridFit'
    $g.FillEllipse((New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb(30, 41, 59))), 0, 0, $size, $size)
    $font = New-Object System.Drawing.Font 'Segoe UI Emoji', 120
    $fmt  = New-Object System.Drawing.StringFormat
    $fmt.Alignment = 'Center'; $fmt.LineAlignment = 'Center'
    $g.DrawString([char]::ConvertFromUtf32(0x1F3E1), $font, [System.Drawing.Brushes]::White,
                  (New-Object System.Drawing.RectangleF 0, 8, $size, $size), $fmt)
    $g.Dispose()

    $png = New-Object System.IO.MemoryStream
    $bmp.Save($png, [System.Drawing.Imaging.ImageFormat]::Png)
    $bytes = $png.ToArray()

    $out = New-Object System.IO.BinaryWriter ([System.IO.File]::Create($icon))
    $out.Write([UInt16]0); $out.Write([UInt16]1); $out.Write([UInt16]1)      # ICONDIR: reserved, type=icon, count
    $out.Write([byte]0); $out.Write([byte]0); $out.Write([byte]0); $out.Write([byte]0) # 256x256, no palette
    $out.Write([UInt16]1); $out.Write([UInt16]32)                             # planes, bit depth
    $out.Write([UInt32]$bytes.Length); $out.Write([UInt32]22)                 # image size, offset
    $out.Write($bytes)
    $out.Close()
}

$shell    = New-Object -ComObject WScript.Shell
$shortcut = $shell.CreateShortcut((Join-Path ([Environment]::GetFolderPath('Desktop')) 'Ingatlan Radar.lnk'))
$shortcut.TargetPath       = $launcher
$shortcut.WorkingDirectory = $repo
$shortcut.IconLocation     = $icon
$shortcut.Description      = 'Start Ingatlan Radar (PostgreSQL, backend, frontend)'
$shortcut.Save()

Write-Host "Shortcut created on the desktop -> $launcher"
