# SSL Certificate Generation Script
# Run this script to generate SSL certificates for HTTPS

param(
    [string]$Domain = "localhost",
    [string]$OutputPath = "./ssl"
)

# Create SSL directory if it doesn't exist
if (!(Test-Path $OutputPath)) {
    New-Item -ItemType Directory -Path $OutputPath -Force | Out-Null
}

# Generate private key
$privateKeyPath = "$OutputPath/private.pem"
$certificatePath = "$OutputPath/certificate.pem"

# Generate self-signed certificate using PowerShell
$cert = New-SelfSignedCertificate `
    -DnsName $Domain `
    -CertStoreLocation "Cert:\CurrentUser\My" `
    -NotAfter (Get-Date).AddYears(1) `
    -KeyAlgorithm RSA `
    -KeyLength 2048 `
    -KeyExportPolicy Exportable `
    -KeyUsage DigitalSignature, KeyEncipherment `
    -Subject "CN=$Domain"

Write-Host "Certificate created successfully!" -ForegroundColor Green
Write-Host "Certificate Thumbprint: $($cert.Thumbprint)" -ForegroundColor Cyan

# Export to PFX
$pfxPath = "$OutputPath/certificate.pfx"
$pfxPassword = Read-Host "Enter password for PFX file (or press Enter for no password)" -AsSecureString
$pfxBytes = Export-PfxCertificate -Cert "Cert:\CurrentUser\My\$($cert.Thumbprint)" -FilePath $pfxPath -Password $pfxPassword

Write-Host "PFX exported to: $pfxPath" -ForegroundColor Green

# Convert to PEM format (for Nginx)
Write-Host "`nFor Nginx, use the PFX file with this command:" -ForegroundColor Yellow
Write-Host "openssl pkcs12 -in $pfxPath -out $certificatePath -nokeys -passin pass:YOUR_PASSWORD" -ForegroundColor White
Write-Host "openssl pkcs12 -in $pfxPath -out $privateKeyPath -nocerts -passin pass:YOUR_PASSWORD -passout pass:YOUR_PASSWORD" -ForegroundColor White

# Clean up from personal store (optional)
# Remove-Item "Cert:\CurrentUser\My\$($cert.Thumbprint)"

Write-Host "`nDone! Certificate files generated in: $OutputPath" -ForegroundColor Green
