$f = 'C:\Users\Damir\AppData\Local\Temp\opencode\db1.bin'
$b = [IO.File]::ReadAllBytes($f)
"len=$($b.Length)"
for ($i = 0; $i -lt [Math]::Min(48, $b.Length); $i++) { "{0:X2} " -f $b[$i] }
"---"
$s = [Text.Encoding]::UTF8.GetString($b)
"url=" + $s.Contains('https://images.unsplash.com')
"docpath=" + $s.Contains('/documents/')
"phone=" + $s.Contains('+7 (900) 111-22-33')
"sqliteHeader=" + $s.Contains('SQLite format 3')
