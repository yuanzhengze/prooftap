# ProofTap · 改稿台（Android）

在手机预览里改 HTML 文字，保存后尽量写回原来的文件。  
Edit HTML text in the phone preview, then save it back to the original file when Android allows it.

安装包：[ProofTap.apk](https://github.com/yuanzhengze/prooftap/releases/latest/download/ProofTap.apk)

---

## 中文

### 安装

1. 下载 [ProofTap.apk](https://github.com/yuanzhengze/prooftap/releases/latest/download/ProofTap.apk)，拷到手机。
2. 在手机上打开这个文件。如果系统提示禁止安装未知应用，先允许当前文件管理器或浏览器安装应用。
3. 安装完成后打开 **ProofTap**。

也可以用电脑安装（手机打开 USB 调试）：

```bash
adb install -r dist/ProofTap.apk
```

这是调试签名的安装包，适合直接安装试用。

### 怎么用

1. 点「打开 HTML 文件」，从手机里选一份文稿。也可以先点「先打开样例试试」。
2. 在预览里用手指点文字，直接改。
3. 点屏幕下方的「保存」。
4. 如果还有没保存的修改，按系统返回键会先问你。

在微信、飞书里打开 HTML 文件时，选「用其他应用打开」或「更多打开方式」，再选 ProofTap，就会直接进入这一页。从这些应用过来的文件通常不能写回原处，保存时请另存一份。

系统通常只授权你点中的那一个文件。图片如果放在 HTML 旁边，请改用「打开文件夹」，预览才能读到这些图。读不到时，页面上会用文字说明。

能写回原文件时，改稿台只改文字，标签、样式和脚本尽量留在原处。写不回去时，可以另存一份。每次保存都会留下改之前的备份。

---

## English

### Install

1. Download [ProofTap.apk](https://github.com/yuanzhengze/prooftap/releases/latest/download/ProofTap.apk) and copy it onto the phone.
2. Open the file on the phone. If Android blocks unknown apps, allow installs from the file manager or browser you used.
3. Open **ProofTap**.

Or install from a computer with USB debugging on:

```bash
adb install -r dist/ProofTap.apk
```

This APK is debug-signed so it can be installed directly for trying the app.

### Use

1. Tap **Open an HTML file** and pick a document. Or tap **Try the sample page**.
2. Tap the text in the preview and edit it.
3. Tap **Save** at the bottom of the screen.
4. If there are unsaved edits, the system Back button asks before leaving.

In WeChat or Feishu, open an HTML file, choose **Open with another app** or **More ways to open**, then pick ProofTap. Files handed over this way usually cannot be written back, so save a copy.

Android usually grants only the file you picked. If images sit next to the HTML, open the folder that holds them. If the app cannot read those images, the preview says so in plain language.

When the original file is writable, ProofTap patches only the text and leaves tags, styles, and scripts in place when it can. If write-back is impossible, save a copy. Each save keeps a backup of the previous content.
