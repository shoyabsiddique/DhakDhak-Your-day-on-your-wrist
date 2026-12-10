# A 240x240 background written as the watch wants it: RGB565, high byte first.
# The bottom third stays black because the watch draws the time there.
Add-Type -AssemblyName System.Drawing
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$bmp = New-Object System.Drawing.Bitmap 240, 240
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = 'AntiAlias'
$g.TextRenderingHint = 'AntiAliasGridFit'
$g.Clear([System.Drawing.Color]::Black)
function C($r, $gr, $b) { [System.Drawing.Color]::FromArgb(255, $r, $gr, $b) }
function Brush($c) { New-Object System.Drawing.SolidBrush $c }
function P($x, $y) { New-Object System.Drawing.PointF $x, $y }

$sun = New-Object System.Drawing.Rectangle 70, 44, 100, 100
$fill = New-Object System.Drawing.Drawing2D.LinearGradientBrush $sun, (C 255 214 10), (C 255 45 85), 90.0
$g.FillEllipse($fill, $sun)
foreach ($y in 104, 117, 128) { $g.FillRectangle((Brush (C 0 0 0)), 60, $y, 120, 4) }
$g.FillPolygon((Brush (C 94 92 230)), [System.Drawing.PointF[]]@((P 0 146), (P 62 82), (P 124 146)))
$g.FillPolygon((Brush (C 48 176 199)), [System.Drawing.PointF[]]@((P 92 146), (P 170 92), (P 240 146)))
$g.FillRectangle((Brush (C 0 0 0)), 0, 146, 240, 94)

$font = New-Object System.Drawing.Font 'Segoe UI', 15, ([System.Drawing.FontStyle]::Bold), ([System.Drawing.GraphicsUnit]::Pixel)
$centre = New-Object System.Drawing.StringFormat
$centre.Alignment = 'Center'
$g.DrawString('OUR FACE', $font, (Brush (C 255 255 255)), (P 120 18), $centre)

$bmp.Save((Join-Path $here 'sunset.png'), [System.Drawing.Imaging.ImageFormat]::Png)
$thumb = New-Object System.Drawing.Bitmap $bmp, 140, 140
$raw = New-Object byte[] ((240 * 240 + 140 * 140) * 2)
$i = 0
foreach ($image in $bmp, $thumb) {
for ($y = 0; $y -lt $image.Height; $y++) {
    for ($x = 0; $x -lt $image.Width; $x++) {
        $p = $image.GetPixel($x, $y)
        $v = (($p.R -shr 3) -shl 11) -bor (($p.G -shr 2) -shl 5) -bor ($p.B -shr 3)
        if ($v -eq 0x0821) { $v++ }   # reserved: the watch reads it as the start of a compressed image
        $raw[$i++] = $v -shr 8
        $raw[$i++] = $v -band 0xFF
    }
}
}
[System.IO.File]::WriteAllBytes((Join-Path $here 'sunset.bin'), $raw)
