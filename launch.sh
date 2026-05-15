#!/bin/bash
# OSRS Jukebox - Quick Launch Script

# 1. Kill any existing servers on 8080
fuser -k 8080/tcp 2>/dev/null || true

# 2. Get IP address
IP=$(hostname -I | awk '{print $1}')
PUBLIC_IP=$(curl -s ifconfig.me || echo "unknown")

echo "------------------------------------------------"
echo "OSRS Jukebox Launcher"
echo "------------------------------------------------"
echo "Local Access:  http://localhost:8080/osrs_3d.html"
echo "Network Access: http://$IP:8080/osrs_3d.html"
echo "VPS Public Access: http://$PUBLIC_IP:8080/osrs_3d.html"
echo "------------------------------------------------"
echo "Press Ctrl+C to stop the server."
echo ""

# 3. Start the server
python3 -m http.server 8080
