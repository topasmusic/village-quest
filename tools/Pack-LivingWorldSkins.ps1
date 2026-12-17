param(
    [Parameter(Mandatory)][string]$SourceDirectory,
    [Parameter(Mandatory)][string]$TextureDirectory,
    [Parameter(Mandatory)][string]$PreviewDirectory,
    [switch]$ConstructionWorkers
)

$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

# U, V, width, height, depth, then the overlay's U and V. Classic/Wide arms are four texels.
$cubes = @(
    @(0, 0, 8, 8, 8, 32, 0), @(16, 16, 8, 12, 4, 16, 32),
    @(40, 16, 4, 12, 4, 40, 32), @(32, 48, 4, 12, 4, 48, 48),
    @(0, 16, 4, 12, 4, 0, 32), @(16, 48, 4, 12, 4, 0, 48)
)
$profiles = if ($ConstructionWorkers) { @('carpenter','mason') } else { @('nela','tarin','bera') }
$accents = @('#6b8992', '#a97855', '#78835a')

# Fronts are drawn at native resolution. Sampling a detailed study into eight texels
# let the source eye line, hair and background cross individual UV faces.
$heads = @{
    carpenter = @{
        front = @('hHHhHHhh','HHhssHhh','hssssssh','HSsSSsSh','sweSSews','sSsllsSs','hBsmmsBh','hBBbbBBh')
        palette = @{ h='#382922'; H2='#5f4030'; s='#aa643e'; s2='#8c5034'; l='#bf754b'; m='#744532'; w='#e4c9a2'; e='#302622'; b='#514944'; b2='#77706b' }
        fringe = @('.HHhHHh.','HHh..hHH','h......h','........','........','........','........','........')
        side = @('hhHHHhhh','HHhhHHhh','hhh..hhh','hh....hh','.......h','........','.....bBB','...hBBbh')
        back = @('hHHhhHHh','hHHHhHHh','hhhhhhhh','hhHHhHhh','hhhhhhhh','...hh...','........','........')
    }
    mason = @{
        front = @('hHHhhhHh','HHhsshHH','hhsssshh','hssSSssh','sweSSews','sSsllsSs','hssllssh','hssmmssh')
        palette = @{ h='#643624'; H2='#a45131'; s='#c9855c'; s2='#b26b4c'; l='#d3946b'; m='#9e583e'; w='#f1d8af'; e='#382b28' }
        fringe = @('.HHHhhH.','HHH...hH','h......h','h......h','........','........','........','........')
        side = @('hHHhHHhh','HHHhHHhh','hHH..hhh','hh....hh','......hh','......hh','......hh','.......h')
        back = @('hHHHHHhh','hhHHHHhh','hhhHhhhh','...Hh...','...hH...','...Hh...','...hh...','...HH...')
    }
    nela = @{
        front = @('hHHHHHHh', 'HhhsshhH', 'hhsssshh', 'hsSssSsh', 'sweSSews', 'sweLLews', 'SssllssS', 'ssSmmSss')
        palette = @{ h='#726e68'; H2='#b0aba0'; s='#a7684e'; s2='#935943'; l='#b87a5a'; m='#855043'; w='#e1d2b9'; e='#413331' }
        fringe = @('.hHHHHh.', 'hh....hh', 'H......H', 'h......h', '........', '........', '........', '........')
        side = @('hhHHHHhh', 'hHHhhhhH', 'hhhh..hh', '..hh..hh', '......hH', '......hh', '......hh', '......h.')
        back = @('hhhHHhhh', 'hhHHHHhh', 'hhhhhhhh', '..hhhh..', '..hHHh..', '...hh...', '...hh...', '........')
    }
    tarin = @{
        front = @('HhhhhHHh', 'hhHssHhh', 'hssssssh', 'hsSssSsh', 'sweSSews', 'SweLLewS', 'hhsmmshh', 'hhhllhhh')
        palette = @{ h='#463025'; H2='#64483a'; s='#ab7352'; s2='#955d43'; l='#bd8660'; m='#6d4434'; w='#e8d6b4'; e='#32251f' }
        fringe = @('.hhhHHh.', 'hHHh..hh', 'hh.....h', '........', '........', '........', '........', '........')
        side = @('hhhHHhhh', 'hhhhHHhh', 'hh...hhh', '......hh', '.......h', '........', '........', '........')
        back = @('hhhHHhhh', 'hhhhhhhh', 'hhhhhhhh', 'h..hh..h', '........', '........', '........', '........')
    }
    bera = @{
        front = @('rrRrrRrr', 'rRRrrRRr', 'hssssssh', 'hssSSssh', 'sweSSews', 'SweLLewS', 'SssllssS', 'sssmmsss')
        palette = @{ h='#50362d'; H2='#735143'; s='#bd8263'; s2='#a96e52'; l='#cf9470'; m='#995d50'; w='#e9d6bf'; e='#473229'; r='#9b4538'; R2='#b85743' }
        fringe = @('rrRRRRrr', 'RRrrrrRR', 'h......h', '........', '........', '........', '........', '........')
        side = @('rrrRRrrr', 'RRrrrrRR', 'h.....hh', '.......h', '........', '........', '........', '........')
        back = @('rrrRRrrr', 'RRrrrrRR', 'hhhRRhhh', '...rRr..', '....rr..', '....r...', '........', '........')
    }
}

function Get-Rectangles($cube, [bool]$overlay) {
    $u, $v, $w, $h, $d, $ou, $ov = $cube
    if ($overlay) { $u, $v = $ou, $ov }
    @(@(($u+$d), ($v+$d), $w, $h), @($u, ($v+$d), $d, $h),
      @(($u+2*$d+$w), ($v+$d), $w, $h), @(($u+$d+$w), ($v+$d), $d, $h),
      @(($u+$d), $v, $w, $d), @(($u+$d+$w), $v, $w, $d))
}

function Copy-Panel($atlas, $skin, [int]$tile, $rect, [double]$left = 0.015, [double]$right = 0.985,
                    [double]$top = 0.015, [double]$bottom = 0.985) {
    $x, $y, $w, $h = $rect
    for ($row = 0; $row -lt $h; $row++) {
        for ($col = 0; $col -lt $w; $col++) {
            $sx = [math]::Floor((($tile % 4) + $left + ($col + 0.5) / $w * ($right - $left)) * $atlas.Width / 4)
            $sy = [math]::Floor(([math]::Floor($tile / 4) + $top + ($row + 0.5) / $h * ($bottom - $top)) * $atlas.Height / 4)
            $pixel = $atlas.GetPixel($sx, $sy)
            $skin.SetPixel($x + $col, $y + $row, [System.Drawing.Color]::FromArgb(255, $pixel))
        }
    }
}

function Set-RaisedTexel($skin, $base, $overlay, [int]$x, [int]$y) {
    $skin.SetPixel($overlay[0] + $x, $overlay[1] + $y, $skin.GetPixel($base[0] + $x, $base[1] + $y))
}

function Get-HeadColor($palette, [char]$texel) {
    $key = switch -CaseSensitive ($texel) {
        'H' { 'H2' }
        'R' { 'R2' }
        'B' { 'b2' }
        'S' { 's2' }
        'L' { 'l' }
        default { [string]$texel }
    }
    [System.Drawing.ColorTranslator]::FromHtml($palette[$key])
}

function Write-Head($skin, $profile, $faces, $overlay) {
    $design = $heads[$profile]
    $style = $design.palette
    $front = $design.front
    for ($side = 0; $side -lt 6; $side++) {
        $u, $v, $width, $height = $faces[$side]
        for ($y = 0; $y -lt $height; $y++) {
            for ($x = 0; $x -lt $width; $x++) {
                $texel = if ($side -eq 0) { $front[$y][$x] }
                    elseif ($side -eq 5) { if ($x -in 2..5 -and $y -in 0..5) { 's' } else { 'h' } }
                    elseif ($profile -eq 'bera' -and ($side -eq 4 -or $y -le 1)) {
                        if (($x + 2 * $y) % 4 -eq 0) { 'R' } else { 'r' }
                    }
                    elseif ($side -in 1,3) {
                        $distance = if ($side -eq 1) { 7 - $x } else { $x }
                        if ($distance -eq 0) { $front[$y][$(if ($side -eq 1) {0} else {7})] }
                        elseif ($distance -eq 1 -and $y -in 3..7) { 'S' }
                        elseif (($distance -eq 2 -and $y -in 4..6) -or ($distance -eq 3 -and $y -eq 5)) { 'S' }
                        elseif ($distance -eq 3 -and $y -eq 4) { 'l' }
                        elseif ($profile -eq 'tarin' -and $distance -le 3 -and $y -eq 7) { 'h' }
                        elseif (($x + $y) % 5 -eq 0) { 'H' } else { 'h' }
                    }
                    elseif ($profile -eq 'nela' -and $side -eq 2 -and $x -in 3..5 -and $y -in 4..6) { 'H' }
                    elseif (($x + 2 * $y) % 5 -eq 0) { 'H' } else { 'h' }
                $skin.SetPixel($u + $x, $v + $y, (Get-HeadColor $style $texel))
            }
        }
    }
    for ($side = 0; $side -lt 5; $side++) {
        $u, $v, $width, $height = $overlay[$side]
        for ($y = 0; $y -lt $height; $y++) {
            for ($x = 0; $x -lt $width; $x++) {
                $texel = switch ($side) {
                    0 { $design.fringe[$y][$x] }
                    1 { $design.side[$y][$x] }
                    2 { $design.back[$y][$x] }
                    3 { $design.side[$y][7-$x] }
                    4 {
                        if ($profile -eq 'bera') { if (($x + $y) % 4 -eq 0) { 'R' } else { 'r' } }
                        elseif (($x + 2 * $y) % 5 -eq 0) { 'H' } else { 'h' }
                    }
                }
                if ($texel -ne '.') { $skin.SetPixel($u + $x, $v + $y, (Get-HeadColor $style $texel)) }
            }
        }
    }
}

function Write-Views($skin, [string]$name) {
    $scale = 5
    $view = [System.Drawing.Bitmap]::new(6 * 22 * $scale, 36 * $scale, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $graphics = [System.Drawing.Graphics]::FromImage($view)
    try {
        $graphics.Clear([System.Drawing.ColorTranslator]::FromHtml('#ded5c2'))
        for ($side = 0; $side -lt 6; $side++) {
            $panels = switch ($side) {
                0 { @(@(0,7,2), @(1,7,10), @(2,3,10), @(3,15,10), @(4,7,22), @(5,11,22)) }
                1 { @(@(0,7,2), @(2,9,10), @(4,9,22)) }
                2 { @(@(0,7,2), @(1,7,10), @(2,15,10), @(3,3,10), @(4,11,22), @(5,7,22)) }
                3 { @(@(0,7,2), @(3,9,10), @(5,9,22)) }
                4 { @(@(2,3,16), @(3,15,16), @(0,7,14)) }
                5 { @(@(2,3,16), @(3,15,16), @(4,7,16), @(5,11,16)) }
            }
            foreach ($panel in $panels) {
                $part, $px, $py = $panel
                $base = @(Get-Rectangles $cubes[$part] $false)[$side]
                $overlay = @(Get-Rectangles $cubes[$part] $true)[$side]
                for ($row = 0; $row -lt $base[3]; $row++) {
                    for ($col = 0; $col -lt $base[2]; $col++) {
                        $color = $skin.GetPixel($overlay[0] + $col, $overlay[1] + $row)
                        if ($color.A -eq 0) { $color = $skin.GetPixel($base[0] + $col, $base[1] + $row) }
                        $brush = [System.Drawing.SolidBrush]::new($color)
                        try {
                            $graphics.FillRectangle($brush, ($side * 22 + $px + $col) * $scale,
                                ($py + $row) * $scale, $scale, $scale)
                        } finally { $brush.Dispose() }
                    }
                }
            }
        }
        $view.Save((Join-Path $PreviewDirectory "$name.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    } finally { $graphics.Dispose(); $view.Dispose() }
}

foreach ($folder in @($TextureDirectory, $PreviewDirectory)) {
    [void][System.IO.Directory]::CreateDirectory($folder)
}
foreach ($profile in $profiles) {
    $atlas = [System.Drawing.Bitmap]::new((Join-Path $SourceDirectory "$profile.png"))
    $skin = [System.Drawing.Bitmap]::new(64, 64, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    try {
        $head = @(Get-Rectangles $cubes[0] $false)
        $overlay = @(Get-Rectangles $cubes[0] $true)
        Write-Head $skin $profile $head $overlay
        $body = @(Get-Rectangles $cubes[1] $false)
        $jacket = @(Get-Rectangles $cubes[1] $true)
        Copy-Panel $atlas $skin 6 $body[0] 0.07 0.93
        if ($ConstructionWorkers) {
            Copy-Panel $atlas $skin 8 $body[2] 0.17 0.82
            Copy-Panel $atlas $skin 7 $body[1] 0.28 0.63
            Copy-Panel $atlas $skin 9 $body[3] 0.34 0.64
        } else {
            Copy-Panel $atlas $skin 7 $body[2] 0.07 0.93
            Copy-Panel $atlas $skin 6 $body[1] 0.07 0.25
            Copy-Panel $atlas $skin 7 $body[3] 0.74 0.93
        }
        Copy-Panel $atlas $skin 6 $body[4] 0.13 0.87 0.02 0.20
        Copy-Panel $atlas $skin 7 $body[5] 0.13 0.87 0.82 0.98
        foreach ($x in 2..5) { Set-RaisedTexel $skin $body[0] $jacket[0] $x 8 }
        if ($profile -eq 'tarin') {
            foreach ($x in 5..7) {
                foreach ($y in 8..10) { Set-RaisedTexel $skin $body[2] $jacket[2] $x $y }
            }
        }
        for ($limb = 2; $limb -lt 6; $limb++) {
            $faces = @(Get-Rectangles $cubes[$limb] $false)
            if ($ConstructionWorkers) {
                $front = if ($limb -le 3) { 8 + $limb } else { 12 }
                $rear = if ($limb -le 3) { $front } else { 13 }
                $side = if ($limb -le 3) { $front } else { 14 }
                Copy-Panel $atlas $skin $front $faces[0] 0.36 0.60
                Copy-Panel $atlas $skin $rear $faces[2] 0.36 0.60
                Copy-Panel $atlas $skin $side $faces[1] 0.36 0.58
                Copy-Panel $atlas $skin $side $faces[3] 0.36 0.58
                Copy-Panel $atlas $skin $front $faces[4] 0.36 0.60 0.03 0.18
                Copy-Panel $atlas $skin $rear $faces[5] 0.36 0.60 0.87 0.98
            } else {
                $front = 8 + 2 * ($limb - 2)
                Copy-Panel $atlas $skin $front $faces[0] 0.31 0.66
                Copy-Panel $atlas $skin ($front+1) $faces[2] 0.31 0.66
                Copy-Panel $atlas $skin $front $faces[1] 0.31 0.48
                Copy-Panel $atlas $skin ($front+1) $faces[3] 0.51 0.66
                Copy-Panel $atlas $skin $front $faces[4] 0.31 0.66 0.02 0.16
                Copy-Panel $atlas $skin ($front+1) $faces[5] 0.31 0.66 0.87 0.98
            }
            if ($limb -le 3) {
                $hands = $heads[$profile].palette
                foreach ($side in 0,1,2,3,5) {
                    $x, $y, $w, $h = $faces[$side]
                    $first = if ($side -eq 5) { 0 } else { $h - 3 }
                    for ($row = $first; $row -lt $h; $row++) {
                        for ($col = 0; $col -lt $w; $col++) {
                            $tone = if ($side -eq 5 -or $col -eq 0) { 'S' } else { 's' }
                            $skin.SetPixel($x+$col, $y+$row, (Get-HeadColor $hands $tone))
                        }
                    }
                }
            }
        }
        for ($variant = 0; $variant -lt $accents.Count; $variant++) {
            $accent = [System.Drawing.ColorTranslator]::FromHtml($accents[$variant])
            $side = if ($profile -eq 'tarin') { 2 } else { 0 }
            $tag = $jacket[$side]
            $skin.SetPixel($tag[0] + 5, $tag[1] + 9, $accent)
            $skin.SetPixel($tag[0] + 5, $tag[1] + 10, $accent)
            $prefix = if ($ConstructionWorkers) { 'worker' } else { 'specialist' }
            $name = '{0}_{1}_{2}' -f $prefix, $profile, $variant
            $skin.Save((Join-Path $TextureDirectory "$name.png"), [System.Drawing.Imaging.ImageFormat]::Png)
            Write-Views $skin $name
        }
    } finally { $skin.Dispose(); $atlas.Dispose() }
}

if ($ConstructionWorkers) { return }

# Ranked leaders use an original speaker face under the rank clothing and hat.
foreach ($rank in 'count','sovereign') {
    foreach ($variant in 'm','f') {
        $name = "leader_${rank}_$variant"
        $rankPath = Join-Path $TextureDirectory "$name.png"
        if (-not (Test-Path -LiteralPath $rankPath)) { continue }
        $rankSkin = [System.Drawing.Bitmap]::new($rankPath)
        $speaker = [System.Drawing.Bitmap]::new((Join-Path $TextureDirectory "leader_speaker_$variant.png"))
        try {
            $head = @(Get-Rectangles $cubes[0] $false)
            foreach ($rect in $head) {
                $u, $v, $w, $h = $rect
                for ($row = 0; $row -lt $h; $row++) {
                    for ($col = 0; $col -lt $w; $col++) {
                        $rankSkin.SetPixel($u+$col, $v+$row, $speaker.GetPixel($u+$col, $v+$row))
                    }
                }
            }
            Write-Views $rankSkin $name
        } finally { $rankSkin.Dispose(); $speaker.Dispose() }
    }
}
