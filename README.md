# OSRS Clone: Animation Jukebox

## 🌐 QUICK ACCESS (External Devices)
To view the 3D model on your **Work Laptop, Phone, or Tablet**:

1.  **Run the Launch Script:**
    ```bash
    ./launch.sh
    ```
2.  **Open your browser to the URL shown in the terminal:**
    *   **Tailscale / Private Network:** Use the `Network Access` URL.
    *   **VPS Public IP:** Use the `VPS Public Access` URL.

The `launch.sh` script automatically detects these static IPs for you and prints the direct links.

---

## 🚀 Development Workflow

### 1. Build and Export Animations
If you modify the Java code or want to export different animations:
```bash
./scripts/run_exporter.sh
```

### 2. Live Updates
*   **Changing Java Code:** Run `./scripts/run_exporter.sh` then **Refresh** your browser.
*   **Changing HTML/JS:** Simply **Save** the file and **Refresh** your browser.

---

## 📂 Project Structure
- `src/exporter`: Java source for the cache-to-gltf engine.
- `osrs_3d.html`: The WebGL jukebox viewer.
- `assets/`: Generated GLTF files.
- `cache/`: The raw OSRS cache files.
- `launch.sh`: Helper to start the web server and show access URLs.
