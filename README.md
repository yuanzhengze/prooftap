<p align="center">
  <img src="docs/banner.png" alt="ProofTap · 改稿台" width="920">
</p>

<p align="center">
  <a href="#zh">中文</a>
  ·
  <a href="#en">English</a>
  ·
  <a href="https://github.com/yuanzhengze/prooftap/archive/refs/heads/main.zip">下载 ZIP</a>
  ·
  <a href="使用说明.txt">使用说明</a>
  ·
  <a href="LICENSE">MIT</a>
</p>

<p align="center">
  <img alt="License: MIT" src="https://img.shields.io/badge/license-MIT-3a403c">
  <img alt="Python 3" src="https://img.shields.io/badge/Python-3-b4332a">
  <img alt="macOS and Windows" src="https://img.shields.io/badge/macOS%20%7C%20Windows-local-3a403c">
</p>

<p align="center">
  <img src="docs/home.png" alt="ProofTap 文稿列表" width="860">
</p>

<p align="center">
  <img src="docs/editor.png" alt="在预览里直接改 HTML 文字" width="860">
</p>

---

<a id="zh"></a>

## 中文

在预览里直接改 HTML 文字，保存后写回原来的文件。不用安装依赖，不用写代码。

### 开始

1. 点这里下载：[ProofTap ZIP](https://github.com/yuanzhengze/prooftap/archive/refs/heads/main.zip)。也可以在本页点绿色的 **Code**，再点 **Download ZIP**。
2. 解压后，Mac 双击 [`打开改稿台.command`](打开改稿台.command)。Windows 双击 [`打开改稿台.bat`](打开改稿台.bat)。
3. 浏览器会自动打开。

如果系统提示需要 Python，先安装 [Python 3](https://www.python.org/downloads/)，再双击一次。

Mac 如果提示无法打开，在 [`打开改稿台.command`](打开改稿台.command) 上右键，选「打开」，再确认一次。

启动后出现的窗口不要关。关掉以后就不能保存。用完后回到那个窗口，按 `Control+C`。更短的步骤见 [`使用说明.txt`](使用说明.txt)。

### 怎么改

1. 点「选择文件夹」，选中放着 HTML 的文件夹。也可以把 HTML 拖进页面。
2. 点开一个文件。
3. 在预览里点文字，直接改。
4. 按 `Command+S` 或 `Ctrl+S`，或点「保存」。

第一次可以先打开自带的 [`文稿/示例.html`](文稿/示例.html)。

图片要和 HTML 放在同一个文件夹里，预览才能显示。

第一次保存时，原文件会备份成 `文件名.html.bak`。

### 它会改什么

只改你点过的文字。标签、样式、脚本会留在原处。

如果这次改动让页面结构和源文件对不上，改稿台会整页写回，并保留备份。

### 命令行

```bash
python3 server.py
python3 server.py /path/to/html-folder
```

| 文件 | 用途 |
| --- | --- |
| [`打开改稿台.command`](打开改稿台.command) | Mac 双击启动 |
| [`打开改稿台.bat`](打开改稿台.bat) | Windows 双击启动 |
| [`server.py`](server.py) | 本地服务，只依赖 Python 3 |
| [`文稿/示例.html`](文稿/示例.html) | 自带样例 |
| [`使用说明.txt`](使用说明.txt) | 三步说明 |

---

<a id="en"></a>

## English

Edit HTML text in the rendered preview, then save it back to the original file. No extra packages. No coding.

### Start

1. Download the [ProofTap ZIP](https://github.com/yuanzhengze/prooftap/archive/refs/heads/main.zip). You can also click the green **Code** button on this page, then **Download ZIP**.
2. Unzip it. On a Mac, double-click [`打开改稿台.command`](打开改稿台.command). On Windows, double-click [`打开改稿台.bat`](打开改稿台.bat).
3. The browser opens by itself.

If the system asks for Python, install [Python 3](https://www.python.org/downloads/) and double-click again.

If a Mac says the file cannot be opened, right-click [`打开改稿台.command`](打开改稿台.command), choose **Open**, and confirm.

Leave the window that appears after launch open. Closing it stops saving. When you are done, go back to that window and press `Control+C`. A shorter guide is in [`使用说明.txt`](使用说明.txt).

### Edit

1. Click **选择文件夹** and pick the folder that holds your HTML files. You can also drag HTML files onto the page.
2. Open a file.
3. Click the text in the preview and edit it.
4. Press `Command+S` or `Ctrl+S`, or click **保存**.

Try the bundled [`文稿/示例.html`](文稿/示例.html) first.

Images must sit in the same folder as the HTML, or the preview cannot show them.

The first save keeps a backup named `filename.html.bak`.

### What gets changed

Only the text you edit. Tags, styles, and scripts stay where they are.

If an edit no longer matches the source structure, ProofTap writes the whole page back and keeps the backup.

### Command line

```bash
python3 server.py
python3 server.py /path/to/html-folder
```

| File | Purpose |
| --- | --- |
| [`打开改稿台.command`](打开改稿台.command) | Mac launcher |
| [`打开改稿台.bat`](打开改稿台.bat) | Windows launcher |
| [`server.py`](server.py) | Local server, Python 3 only |
| [`文稿/示例.html`](文稿/示例.html) | Bundled sample |
| [`使用说明.txt`](使用说明.txt) | Three-step guide |

---

## License

[MIT](LICENSE)
