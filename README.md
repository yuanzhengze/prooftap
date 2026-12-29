# 改稿台

在浏览器预览里直接改 HTML 文字，保存后写回原来的文件。

不用安装依赖，不用写代码。双击就能用。

## 开始

1. 打开本页，点绿色的 **Code**，再点 **Download ZIP**，解压。
2. Mac 双击 `打开改稿台.command`。Windows 双击 `打开改稿台.bat`。
3. 浏览器会自动打开。

如果系统提示需要 Python，先安装 [Python 3](https://www.python.org/downloads/)，再双击一次。

Mac 如果提示无法打开，在 `打开改稿台.command` 上右键，选「打开」，再确认一次。

启动后出现的窗口不要关。关掉以后就不能保存。用完后回到那个窗口，按 `Control+C`。

## 怎么改

1. 点「选择文件夹」，选中放着 HTML 的文件夹。也可以把 HTML 拖进页面。
2. 点开一个文件。
3. 在预览里点文字，直接改。
4. 按 `Command+S` 或 `Ctrl+S`，或点「保存」。

第一次可以先打开自带的 `文稿/示例.html`。

图片要和 HTML 放在同一个文件夹里，预览才能显示。

第一次保存时，原文件会备份成 `文件名.html.bak`。

## 它会改什么

只改你点过的文字。标签、样式、脚本会留在原处。

如果这次改动让页面结构和源文件对不上，改稿台会整页写回，并保留备份。

## English

Gaigao is a local HTML proof desk. Double-click the launcher, open a folder of HTML files, edit text in the rendered preview, and save back to the original file.

Python 3 is the only requirement. No npm install.

```bash
python3 server.py
python3 server.py /path/to/html-folder
```

## License

MIT
