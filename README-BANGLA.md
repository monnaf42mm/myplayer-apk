# MyPlayer APK — Termux দিয়ে GitHub-এ আপলোড করে APK বানানো

MX Player-এর মতো লোকাল ভিডিও প্লেয়ার: ফোন থেকে ভিডিও + .srt/.vtt সাবটাইটেল বাছো,
Quality বাটনে কোয়ালিটি বদলাও, স্পিড, সাবটাইটেল সাইজ/সিঙ্ক, জেসচার, লক, ফুলস্ক্রিন।

## ধাপ
1. github.com → + → New repository → নাম `myplayer-apk` → Public → কোনো checkbox-এ টিক নয় → Create
2. ZIP টা ফোনের Download-এ রাখো
3. Termux-এ চালাও:

```bash
cp ~/storage/downloads/myplayer-github-apk.zip ~/
cd ~
unzip -o myplayer-github-apk.zip
cd myplayer-project
git config --global user.name "monnaf42mm"
git config --global user.email "monnaf42mm@users.noreply.github.com"
git init
git branch -M main
git add .
git commit -m "MyPlayer APK project"
git remote add origin https://github.com/monnaf42mm/myplayer-apk.git
git push -u origin main --force
```

Username চাইলে `monnaf42mm`, Password চাইলে GitHub token (repo + workflow অনুমতিসহ)।
4. Repo → Actions → "Build MyPlayer APK" সবুজ হলে run-এ ঢুকে
   Artifacts → myplayer-debug-apk ডাউনলোড → zip খুলে app-debug.apk ইনস্টল।
