# ProofTap · 改稿台

在预览里直接改 HTML 文字，保存后写回原来的文件。  
Edit HTML text in the rendered preview, then save it back to the original file.

---

## 中文

不用安装依赖，不用写代码。双击就能用。

### 开始

1. 打开本页，点绿色的 **Code**，再点 **Download ZIP**，解压。
2. Mac 双击 `打开改稿台.command`。Windows 双击 `打开改稿台.bat`。
3. 浏览器会自动打开。

如果系统提示需要 Python，先安装 [Python 3](https://www.python.org/downloads/)，再双击一次。

Mac 如果提示无法打开，在 `打开改稿台.command` 上右键，选「打开」，再确认一次。

启动后出现的窗口不要关。关掉以后就不能保存。用完后回到那个窗口，按 `Control+C`。

### 怎么改

1. 点「选择文件夹」，选中放着 HTML 的文件夹。也可以把 HTML 拖进页面。
2. 点开一个文件。
3. 在预览里点文字，直接改。
4. 按 `Command+S` 或 `Ctrl+S`，或点「保存」。

第一次可以先打开自带的 `文稿/示例.html`。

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

---

## English

No extra packages. No coding. Double-click to start.

### Start

1. On this page, click the green **Code** button, then **Download ZIP**, and unzip it.
2. On a Mac, double-click `打开改稿台.command`. On Windows, double-click `打开改稿台.bat`.
3. The browser opens by itself.

If the system asks for Python, install [Python 3](https://www.python.org/downloads/) and double-click again.

If a Mac says the file cannot be opened, right-click `打开改稿台.command`, choose **Open**, and confirm.

Leave the window that appears after launch open. Closing it stops saving. When you are done, go back to that window and press `Control+C`.

### Edit

1. Click **选择文件夹** and pick the folder that holds your HTML files. You can also drag HTML files onto the page.
2. Open a file.
3. Click the text in the preview and edit it.
4. Press `Command+S` or `Ctrl+S`, or click **保存**.

Try the bundled `文稿/示例.html` first.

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

---

## License

MIT
