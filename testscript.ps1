echo "Test script $args"

$retval = $args.length

for ($i = 0; $i -lt $args.Length; $i++) {
    Write-Output "Element $i : $($args[$i])"
}
Write-Output "Returning $retval"

exit (-1)
