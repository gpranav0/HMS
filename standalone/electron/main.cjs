const { app, BrowserWindow, dialog, Menu } = require('electron');
const { productName } = require('./package.json');

const defaultUrl = 'https://hms-hospital-management.onrender.com/';

function websiteUrl() {
  const url = new URL(process.env.HMS_WEB_URL || defaultUrl);
  const localHttp = url.protocol === 'http:' &&
    ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname);
  if ((url.protocol !== 'https:' && !localHttp) || url.username || url.password) {
    throw new Error('Use an HTTPS URL or a local HTTP URL without credentials.');
  }
  return url;
}

async function loadWebsite(window, website) {
  while (!window.isDestroyed()) {
    try {
      await window.loadURL(website.href);
      return;
    } catch (error) {
      if (window.isDestroyed() || error.code === 'ERR_ABORTED') return;

      const { response } = await dialog.showMessageBox(window, {
        type: 'warning',
        title: productName,
        message: 'Could not open the HMS website.',
        detail: `Check that ${website.origin} is reachable, then retry.`,
        buttons: ['Retry', 'Close'],
        defaultId: 0,
        cancelId: 1,
      });
      if (response === 1 && !window.isDestroyed()) {
        window.close();
        return;
      }
    }
  }
}

function openWindow(website) {
  const window = new BrowserWindow({
    title: productName,
    width: 1200,
    height: 820,
    minWidth: 760,
    minHeight: 590,
    backgroundColor: '#f6f7f4',
    webPreferences: {
      partition: 'persist:hms-web',
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
    },
  });
  const contents = window.webContents;
  contents.session.setPermissionCheckHandler(() => false);
  contents.session.setPermissionRequestHandler((_contents, _permission, callback) => callback(false));
  function restrictNavigation(event) {
    if (URL.parse(event.url)?.origin !== website.origin) event.preventDefault();
  }
  contents.on('will-frame-navigate', restrictNavigation);
  contents.on('will-redirect', restrictNavigation);
  contents.setWindowOpenHandler(() => ({ action: 'deny' }));
  loadWebsite(window, website).catch(error => console.error(error.message));
}

if (!app.requestSingleInstanceLock()) {
  app.quit();
} else {
  app.on('second-instance', () => {
    const window = BrowserWindow.getAllWindows()[0];
    if (window?.isMinimized()) window.restore();
    window?.focus();
  });
  app.whenReady().then(() => {
    let website;
    try {
      website = websiteUrl();
    } catch {
      dialog.showErrorBox(productName, 'Set HMS_WEB_URL to an HTTPS URL or a local HTTP URL without credentials.');
      app.quit();
      return;
    }
    Menu.setApplicationMenu(null);
    openWindow(website);
    app.on('activate', () => {
      if (BrowserWindow.getAllWindows().length === 0) openWindow(website);
    });
  });
  app.on('window-all-closed', () => {
    if (process.platform !== 'darwin') app.quit();
  });
}
