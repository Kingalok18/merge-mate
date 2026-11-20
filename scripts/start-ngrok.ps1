# Opens a public https address for the local backend so GitHub can deliver webhooks.
# One-time setup:  ngrok config add-authtoken <your token from dashboard.ngrok.com>
# Then:            powershell -File scripts\start-ngrok.ps1
# Copy the "Forwarding https://....ngrok-free.app" address into backend\local.properties as
#   PUBLIC_URL=https://....ngrok-free.app
# restart the backend, and click "Try again" next to the webhook on the Repositories page.
ngrok http 8080
