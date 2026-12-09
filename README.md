# Islamic AI

An Android app that answers questions about Islam from a local database of Quran, Hadith, and tafsir. A Python server on your computer finds the relevant passages, then a local AI model (Ollama) writes the answer using only those passages. The app also shows where the answer came from.

This is a study tool. It is not a fatwa service. The original Arabic and translations shown in the app come from the database. The model is told not to invent Arabic text.

```
Phone app  --question-->  Python server on your computer
                              1. Turn the question into numbers (embedding model)
                              2. Find the closest Quran, Hadith, and tafsir passages
                              3. Ask Ollama to answer using only those passages
                              4. Attach sources, citations, and a confidence score
Phone app  <-- answer + sources + explanation --
```

You need three things running at the same time:

1. **Ollama** (the AI model)
2. **The Python server** in `backend/`
3. **The Android app**, on an emulator or a real phone

---

## What to install first

Install these once. You do not need to be a programmer. Follow the installers and accept the default options.

| Program | Why you need it | Where to get it |
|---|---|---|
| Python 3.11 or 3.12 | Runs the server | [python.org/downloads](https://www.python.org/downloads/) |
| Ollama | Runs the AI model on your computer, with no API key | [ollama.com](https://ollama.com) |
| Android Studio | Builds and runs the phone app | [developer.android.com/studio](https://developer.android.com/studio) |

On Windows, when installing Python, tick **Add python.exe to PATH**.

Python 3.13 and newer can break some of the libraries in this project. Use 3.11 or 3.12.

Check that the tools exist. Open a terminal (Linux/Mac) or Command Prompt (Windows) and run:

```bash
python3 --version
```

Windows often uses `python` instead of `python3`:

```bash
python --version
ollama --version
```

You also need about **10 GB of free disk space**. The first run downloads the AI model (about 2.5 GB) and an embedding model (about 1 GB). `pip install` downloads PyTorch, which is large.

A normal laptop with **8 GB of RAM** can run the recommended model. A computer with a graphics card will answer faster, because Ollama uses the GPU automatically when it finds one. A CPU-only laptop still works. Answers can take 30–90 seconds.

---

## Which AI model to use

The model is a separate download. This project does not ship one inside the code.

**Recommended: `qwen3:4b-instruct`**

This is the model to use on a normal laptop. It follows instructions well and handles both English and Urdu better than the smaller Llama model. The sample `.env` file is already set to this name.

```bash
ollama pull qwen3:4b-instruct
```

Other choices:

| Model | When to use it | Pull command |
|---|---|---|
| `qwen3:4b-instruct` | Best default. Use this unless you have a reason not to. | `ollama pull qwen3:4b-instruct` |
| `llama3.2:3b` | Your laptop is slow or has less than 8 GB RAM. English is fine. Urdu is weaker. | `ollama pull llama3.2:3b` |
| `qwen3:8b` | You have about 16 GB RAM, or a GPU, and you want better answers. | `ollama pull qwen3:8b` |
| `qwen2.5:7b-instruct` | Another strong option if `qwen3:8b` does not run well. | `ollama pull qwen2.5:7b-instruct` |

Any model in `ollama list` can be used. Prefer an **instruct** model. Avoid huge models (14B, 32B, 70B) unless you know your computer can run them. If the model is too big, answers will be very slow or Ollama will fail.

### How to change the model

1. Download it: `ollama pull the-model-name`
2. Open `backend/.env` in any text editor.
3. Change this line to the exact name from `ollama list`:

```
OLLAMA_MODEL=qwen3:4b-instruct
```

4. Stop the Python server (Ctrl+C) and start it again.

The phone app does not pick the model. It only talks to the server. After a restart, open the app settings and tap the connection test. It should show the new model name with a check mark.

Useful `.env` knobs, all explained in `backend/.env.example`:

| Setting | What it does |
|---|---|
| `OLLAMA_MODEL` | Which downloaded model writes the answer |
| `TOP_K` | How many passages are retrieved. `5` is fuller. `3` is faster. |
| `TEMPERATURE` | `0.2` stays close to the sources. Higher numbers make the wording more free. |
| `NUM_CTX` | How much text the model reads at once. `4096` is the safe laptop setting. |
| `EMBED_MODEL` | The search model. Leave this alone unless you rebuild the database. |

Changing `EMBED_MODEL` is a different job from changing `OLLAMA_MODEL`. If you change the embedding model you must run `python ingest.py` again. That step can take about an hour.

---

## 1. Get the code

```bash
git clone https://github.com/ahmedasif11/islamic-ai.git
cd islamic-ai
```

The Quran, Hadith, and tafsir files are already in `backend/data/`. You do not need to download a separate dataset.

---

## 2. Set up the Python server (one time)

Open a terminal in the `backend` folder.

**Linux or Mac**

```bash
cd backend
python3 -m venv venv
source venv/bin/activate
pip install -r requirements.txt
cp .env.example .env
```

**Windows (Command Prompt)**

```bat
cd backend
python -m venv venv
venv\Scripts\activate
pip install -r requirements.txt
copy .env.example .env
```

`pip install` often takes 5–15 minutes. When the environment is active, your prompt starts with `(venv)`.

If `python3` is not found, try `python`.

---

## 3. Download the model and build the search database (one time)

Ollama must be running. On Windows and Mac, open the Ollama app and leave it in the system tray. On Linux, if `ollama list` fails, run `ollama serve` in a **separate** terminal and leave that terminal open.

```bash
ollama pull qwen3:4b-instruct
```

Still inside `backend`, with `(venv)` active:

```bash
python prepare_data.py
```

This reads `backend/data/dataset_output/` and writes `backend/data/islamic_data.jsonl`. That file is large (about 150 MB) and is created on your machine. It is not stored in git.

Do a short test of the search database first (a few minutes):

```bash
python ingest.py --limit 300
```

If that finishes without an error, build the full database. On a laptop CPU this takes about 30–90 minutes. The embedding model (about 1 GB) downloads the first time. If it stops in the middle, run the same command again. Finished chunks are skipped.

```bash
python ingest.py
```

That command indexes Quran, Bukhari, Muslim, and tafsir. To also include the Arabic fiqh text (Al-Umm), run:

```bash
python ingest.py --sources quran,bukhari,muslim,tafsir,fiqh
```

---

## 4. Start the server (every time you use the app)

You need two programs running.

**Terminal 1, only if Ollama is not already open**

```bash
ollama serve
```

**Terminal 2**

Linux or Mac:

```bash
cd backend
source venv/bin/activate
uvicorn main:app --host 0.0.0.0 --port 8000
```

Windows:

```bat
cd backend
venv\Scripts\activate
uvicorn main:app --host 0.0.0.0 --port 8000
```

`--host 0.0.0.0` is required. It lets the phone reach your computer. Leave this terminal open. Stopping it with Ctrl+C stops the app from getting answers.

Check it in a browser: [http://127.0.0.1:8000/docs](http://127.0.0.1:8000/docs)

Open `GET /health` and press **Try it out**, then **Execute**. You want:

- `"ollama": true`
- `"model_installed": true`
- `"documents"` greater than 0

Then open `POST /ask`, press **Try it out**, and use:

```json
{"user_id": "test", "question": "What is the reward of deeds based on?", "language": "English"}
```

A good response contains `answer`, `sources`, and `explanation`.

---

## 5. Run the Android app

The app is a normal Android Studio project in `mobile_app/`. It is written in Java. The package name is `com.islamicai.app`. The lowest Android version it supports is Android 8 (API 26).

### Open the project

1. Install Android Studio and open it.
2. Choose **File → Open** and select the `mobile_app` folder (not the whole `islamic-ai` folder).
3. Wait for **Gradle sync** to finish. The first sync downloads Gradle and Android libraries and can take 5–15 minutes. Stay online.
4. If Android Studio offers to upgrade Gradle or the Android Gradle Plugin, accept the upgrade.
5. If it asks for a JDK, use the JDK bundled with Android Studio (Java 17).

The project does not include a pre-built `gradlew` script. Android Studio creates the Gradle wrapper during sync. You do not need to install Gradle yourself.

### Option A: emulator (easiest, no phone)

1. In Android Studio open **Device Manager** (phone icon on the right).
2. **Create Device** → pick a Pixel phone → **Next**.
3. Download a system image. **API 34** or **API 35** is a good choice. Finish and start the virtual device.
4. Press the green **Run** button. Select the virtual device.
5. On the first screen, enter a name, language, and level.
6. Leave the server address as:

```
http://10.0.2.2:8000
```

`10.0.2.2` is a special address. Inside the emulator it means "the computer running the emulator". `127.0.0.1` will **not** work inside the emulator, because that would mean the emulator itself.

7. Tap **Connection test**. You want three check marks (server, model, database). Then tap **Save**.

### Option B: a real phone, from Android Studio

1. On the phone: **Settings → About phone → Build number**. Tap Build number 7 times. This unlocks Developer options.
2. **Settings → Developer options → USB debugging**: turn it on.
3. Plug the phone into the computer with a data cable. Accept the "Allow USB debugging?" prompt on the phone.
4. Phone and computer must be on the **same Wi-Fi**. Mobile data alone will not reach your computer.
5. Find the computer's Wi-Fi IP address.

Linux:

```bash
hostname -I
```

Mac:

```bash
ipconfig getifaddr en0
```

Windows:

```bat
ipconfig
```

Use the IPv4 address that looks like `192.168.1.5` or `10.0.0.8`. Do not use `127.0.0.1`.

6. In the app settings, set the server to that address, for example `http://192.168.1.5:8000`.
7. In Android Studio, choose your phone in the device list and press **Run**.

If the connection test fails, the server must have been started with `--host 0.0.0.0`. On Windows, allow Python through the firewall on private networks. On Linux, if `ufw` is enabled:

```bash
sudo ufw allow 8000/tcp
```

### Option C: install with adb (no Run button)

`adb` is Android Debug Bridge. It installs apps from the terminal. Android Studio installs it here:

| System | Folder to add to PATH |
|---|---|
| Linux | `$HOME/Android/Sdk/platform-tools` |
| Mac | `$HOME/Library/Android/sdk/platform-tools` |
| Windows | `%LOCALAPPDATA%\Android\Sdk\platform-tools` |

Linux or Mac, for the current terminal:

```bash
export PATH="$HOME/Android/Sdk/platform-tools:$PATH"
adb devices
```

Windows (Command Prompt), if Android Studio installed the SDK in the default place:

```bat
set PATH=%LOCALAPPDATA%\Android\Sdk\platform-tools;%PATH%
adb devices
```

You should see one line per device:

- A real phone looks like `147873756R009175    device`
- An emulator looks like `emulator-5554    device`

If the list says `unauthorized`, unlock the phone and accept the USB debugging prompt, then run `adb devices` again. If it says `no devices`, the cable may be charge-only, or USB debugging is off. For an emulator, start the virtual device in Device Manager first.

Build the app once in Android Studio (**Build → Build APK(s)**), or press **Run** once. The debug APK is created at:

```
mobile_app/app/build/outputs/apk/debug/app-debug.apk
```

From the `islamic-ai` folder:

```bash
adb install -r mobile_app/app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.islamicai.app/.MainActivity
```

`-r` means "replace the copy that is already installed". The second command opens the app.

Useful adb commands:

```bash
adb devices -l          # more detail about each phone or emulator
adb logcat              # live app logs, useful when something crashes
adb uninstall com.islamicai.app
```

The server address rules are the same as above: `http://10.0.2.2:8000` on an emulator, and `http://YOUR-COMPUTER-IP:8000` on a real phone.

---

## What you do every day after setup

Setup (steps 2 and 3) is once. After that:

1. Start Ollama (the app, or `ollama serve`).
2. Start the Python server with `uvicorn` from `backend` (step 4).
3. Open the Android app.

You do **not** need to run `prepare_data.py` or `ingest.py` again unless you change the dataset or the embedding model.

---

## What is inside the app

| Feature | Where |
|---|---|
| Ask a question | Main screen |
| Sources, with a relevance bar | Under each answer, **Sources** |
| Confidence | Chip on each answer |
| Why this answer | **Why?** opens the explanation screen |
| Name, language (Urdu or English), level, sources, server address | Settings |
| Hadith of the day, bookmarks, history, thumbs up / down | Menu |

The explanation screen is there so you can see how the answer was built:

1. How close each retrieved passage is to the question.
2. Which words from the question appear in a passage.
3. Which source numbers the model cited.
4. Which sentences are supported by a source.
5. A confidence score made from those checks.

---

## Data that is included

`prepare_data.py` uses these files:

| File | Used? |
|---|---|
| `quran.jsonl` (Urdu translation) | Yes, joined with Arabic and the English translation of Mufti Taqi Usmani from `data/extra/` |
| `hadith_bukhari.jsonl` | Yes. Empty or broken records are skipped. English translation is joined from `data/extra/` |
| `hadith_muslim.jsonl` | Yes, same as Bukhari |
| `tafsir.jsonl` (Ibn Kathir, Urdu) | Yes, split into shorter chunks |
| `fiqh_shafii.jsonl` (Al-Umm, Arabic) | Optional. Add it with `--sources ...,fiqh` |
| `tafsir_israr.jsonl`, `bayan-ul-quran-*.json` | No. The text extracted from the PDFs is not clean enough |
| `bahar-e-shariat-*.json` | No. The pages did not contain the book text |
| `fiqh_shafii_urdu.jsonl` | No. The text is incomplete |
| `1.json` … `114.json` | No. These repeat `tafsir.jsonl` |

Source texts and translations in `data/extra/` come from [fawazahmed0/quran-api](https://github.com/fawazahmed0/quran-api) and [fawazahmed0/hadith-api](https://github.com/fawazahmed0/hadith-api). The Urdu Ibn Kathir text comes from [spa5k/tafsir_api](https://github.com/spa5k/tafsir_api).

---

## Optional: measure quality

From `backend`, with the server **not** required for the first command:

```bash
python evaluate.py
python evaluate.py --llm
python evaluate.py --llm --compare
```

The first command checks whether the right passages are retrieved. The `--llm` commands also ask the model, so Ollama must be running. Results are written to `eval_results.csv`. Feedback counts from the app are at [http://127.0.0.1:8000/stats](http://127.0.0.1:8000/stats).

---

## Project layout

```
islamic-ai/
├── backend/
│   ├── data/dataset_output/   Quran, Hadith, tafsir files
│   ├── data/extra/            Arabic text and English translations
│   ├── .env.example           copy to .env and edit the model here
│   ├── prepare_data.py        step 1, clean the dataset
│   ├── ingest.py              step 2, build the search database
│   ├── main.py                step 3, the API server
│   ├── rag.py                 retrieval and the model call
│   ├── explain.py             sources, citations, confidence
│   ├── config.py              reads .env
│   └── requirements.txt
└── mobile_app/                Android Studio project (Java)
```

These are created on your machine and are not in git: `backend/venv/`, `backend/.env`, `backend/db/`, `backend/data/islamic_data.jsonl`, and `backend/data/users.db`.

---

## If something fails

| What you see | What to do |
|---|---|
| `ollama: command not found` | Install Ollama and open a new terminal |
| Health says `ollama_not_running` | Open the Ollama app, or run `ollama serve` |
| `model_installed: false` | Run `ollama pull` for the exact name in `backend/.env`, then restart the server |
| `Database khali hai` or `documents: 0` | Run `python prepare_data.py`, then `python ingest.py` |
| `pip install` fails | Use Python 3.11 or 3.12, not 3.13+ |
| App says it cannot connect | Server must use `--host 0.0.0.0`. Emulator address is `http://10.0.2.2:8000`. A real phone needs your computer's Wi-Fi IP, the same Wi-Fi, and port 8000 allowed |
| `adb: command not found` | Add Android SDK `platform-tools` to PATH (see Option C above) |
| `adb devices` is empty | Start the emulator, or enable USB debugging and accept the phone prompt |
| Answers take 1–2 minutes | Normal on a CPU. Set `TOP_K=3` in `.env`. A smaller model is faster |
| Urdu answers are poor | Switch to `qwen3:4b-instruct` or `qwen3:8b`. `llama3.2:3b` is weak at Urdu |
| Gradle sync fails | Check your internet connection, then **File → Sync Project with Gradle Files** |
| You changed `.env` and nothing changed | Stop uvicorn with Ctrl+C and start it again |

---

## License and care

Use the answers as a starting point for study, then check the cited sources. Do not treat the app as a ruling.
