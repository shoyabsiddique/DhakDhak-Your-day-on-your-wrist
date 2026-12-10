# Backgrounds for NoiseFit's "Create your own" face. The watch draws the time itself, at the bottom.
# The art is static: the rings are decoration and do not show real progress.
Add-Type -AssemblyName System.Drawing
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$size = 480

function New-Canvas {
    $bmp = New-Object System.Drawing.Bitmap $size, $size
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'AntiAlias'
    $g.Clear([System.Drawing.Color]::Black)
    return $bmp, $g
}

function Get-Colour($r, $gr, $b, $k = 1.0) {
    [System.Drawing.Color]::FromArgb(255, [int]($r * $k), [int]($gr * $k), [int]($b * $k))
}

# Three activity rings in the upper half: the watch draws the time at the bottom.
$bmp, $g = New-Canvas
$cx = 240; $cy = 168
$rings = @(@(250, 17, 79, 285, 112), @(146, 232, 42, 230, 81), @(30, 234, 239, 175, 50))
foreach ($ring in $rings) {
    $r, $gr, $b, $sweep, $radius = $ring
    $box = New-Object System.Drawing.RectangleF ($cx - $radius), ($cy - $radius), (2 * $radius), (2 * $radius)
    $track = New-Object System.Drawing.Pen (Get-Colour $r $gr $b 0.2), 26
    $g.DrawEllipse($track, $box)
    $pen = New-Object System.Drawing.Pen (Get-Colour $r $gr $b), 26
    $pen.StartCap = 'Round'; $pen.EndCap = 'Round'
    $g.DrawArc($pen, $box, -90, $sweep)
}
$bmp.Save((Join-Path $here 'rings.png'), [System.Drawing.Imaging.ImageFormat]::Png)

# Lime ridges rising from the bottom.
$bmp, $g = New-Canvas
foreach ($ridge in @(@(312, 0.14), @(336, 0.28), @(372, 0.55), @(416, 1.0))) {
    $top, $k = $ridge
    $brush = New-Object System.Drawing.SolidBrush (Get-Colour 182 245 0 $k)
    $g.FillEllipse($brush, -170, $top, 820, 520)
}
$bmp.Save((Join-Path $here 'horizon.png'), [System.Drawing.Imaging.ImageFormat]::Png)
