# Draws the 512x512 store icon and the 1024x500 feature graphic.
Add-Type -AssemblyName System.Drawing
$lime = [Drawing.Color]::FromArgb(255, 0xBC, 0xF2, 0x46)
$black = [Drawing.Color]::FromArgb(255, 0x07, 0x08, 0x05)
# The logo, read from the app's own vector so the two cannot drift apart.
$xml = Get-Content -Raw (Join-Path $PSScriptRoot "../app/src/main/res/drawable/ic_logo.xml")
$data = [regex]::Match($xml, 'pathData="([^"]+)"').Groups[1].Value

function Get-Logo {
    $path = New-Object Drawing.Drawing2D.GraphicsPath
    $x = 0; $y = 0
    foreach ($m in [regex]::Matches($data, '([MHVLCQZ])([^MHVLCQZ]*)')) {
        $n = @([regex]::Matches($m.Groups[2].Value, '-?\d+(\.\d+)?') | ForEach-Object { [single]$_.Value })
        switch ($m.Groups[1].Value) {
            'M' { $x = $n[0]; $y = $n[1] }
            'H' { $path.AddLine($x, $y, $n[0], $y); $x = $n[0] }
            'V' { $path.AddLine($x, $y, $x, $n[0]); $y = $n[0] }
            'L' { $path.AddLine($x, $y, $n[0], $n[1]); $x = $n[0]; $y = $n[1] }
            'C' { $path.AddBezier($x, $y, $n[0], $n[1], $n[2], $n[3], $n[4], $n[5]); $x = $n[4]; $y = $n[5] }
            'Q' {
                # GDI+ only has cubic curves.
                $path.AddBezier($x, $y, $x + 2 * ($n[0] - $x) / 3, $y + 2 * ($n[1] - $y) / 3,
                    $n[2] + 2 * ($n[0] - $n[2]) / 3, $n[3] + 2 * ($n[1] - $n[3]) / 3, $n[2], $n[3])
                $x = $n[2]; $y = $n[3]
            }
            'Z' { $path.CloseFigure() }
        }
    }
    $path
}

# Draws the original 1254-wide artwork into a square of the given size.
function Add-Mark($g, [single]$left, [single]$top, [single]$size) {
    $state = $g.Save()
    $g.TranslateTransform($left, $top)
    $g.ScaleTransform($size / 1254, $size / 1254)
    $g.FillPath((New-Object Drawing.SolidBrush $lime), (Get-Logo))
    $g.Restore($state)
}

function New-Canvas($w, $h) {
    $bmp = New-Object Drawing.Bitmap $w, $h
    $g = [Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = 'AntiAlias'; $g.TextRenderingHint = 'AntiAliasGridFit'
    $g.Clear($black)
    $bmp, $g
}

$bmp, $g = New-Canvas 512 512
Add-Mark $g 0 0 512
$bmp.Save("$PSScriptRoot\icon-512.png", [Drawing.Imaging.ImageFormat]::Png)

$bmp, $g = New-Canvas 1024 500
Add-Mark $g -20 25 450
$big = New-Object Drawing.Font 'Segoe UI', 88, ([Drawing.FontStyle]::Bold), ([Drawing.GraphicsUnit]::Pixel)
$small = New-Object Drawing.Font 'Segoe UI', 36, ([Drawing.FontStyle]::Regular), ([Drawing.GraphicsUnit]::Pixel)
$g.DrawString('DhakDhak', $big, [Drawing.Brushes]::White, 400, 150)
$g.DrawString('Your day on your wrist', $small, (New-Object Drawing.SolidBrush $lime), 408, 268)
# Play refuses a banner with an alpha channel.
$flat = $bmp.Clone((New-Object Drawing.Rectangle 0, 0, 1024, 500), [Drawing.Imaging.PixelFormat]::Format24bppRgb)
$flat.Save("$PSScriptRoot\feature-1024x500.png", [Drawing.Imaging.ImageFormat]::Png)
