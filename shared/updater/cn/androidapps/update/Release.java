package cn.androidapps.update;

import android.content.Context;
import android.content.pm.*;
import android.os.Build;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.regex.*;
import java.util.function.IntConsumer;

final class Release {
    private static final String API = "https://api.github.com/repos/123szb/AndroidApps/releases/";
    private static final int MAX_SIZE = 256 * 1024 * 1024;
    final int code, bytes;
    final long id;
    final String version, digest;

    static class Problem extends IOException {
        Problem(String message) { super(message); }
    }

    private Release(Matcher match, JSONObject asset) throws Exception {
        code = Integer.parseInt(match.group(1));
        version = match.group(2);
        id = asset.getLong("id");
        long size = asset.getLong("size");
        String hash = asset.optString("digest");
        if (id <= 0 || size <= 0 || size > MAX_SIZE || !hash.matches("sha256:[0-9a-f]{64}"))
            throw new Problem("发布包大小或校验信息异常，已停止。");
        bytes = (int)size;
        digest = hash.substring(7);
    }

    private static HttpURLConnection open(String path, String token, boolean binary) throws IOException {
        URL url = new URL(API + path);
        for (int hop=0; hop<4; hop++) {
            HttpURLConnection c = (HttpURLConnection)url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent","AndroidApps-Updater");
            c.setRequestProperty("Accept",binary ? "application/octet-stream" : "application/vnd.github+json");
            // GitHub redirects asset downloads to a signed CDN URL. Never forward credentials.
            if (hop == 0) c.setRequestProperty("Authorization","Bearer " + token);
            int status = c.getResponseCode();
            if (status == 200) return c;
            String redirect = c.getHeaderField("Location");
            c.disconnect();
            if (binary && status>=300 && status<400 && redirect!=null) {
                url = new URL(url,redirect);
                if ("https".equals(url.getProtocol()) && url.getHost().endsWith(".githubusercontent.com")
                        && url.getUserInfo()==null) continue;
                throw new Problem("下载地址不受信任。");
            }
            if (status==401 || status==403 || status==404)
                throw new Problem("无法读取私有发布页。请检查令牌有效期、仓库选择和 Contents 只读权限。");
            throw new Problem("GitHub 暂时无法访问（HTTP " + status + "）。");
        }
        throw new Problem("下载跳转过多，请稍后重试。");
    }

    static Release latest(String pkg, String token) throws Exception {
        HttpURLConnection c = open("latest",token,false);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (InputStream input = c.getInputStream()) {
            byte[] buf = new byte[8192];
            for (int n; (n=input.read(buf))!=-1;) {
                if (data.size()+n>1024*1024) throw new Problem("发布信息异常。");
                data.write(buf,0,n);
            }
        } finally { c.disconnect(); }
        JSONArray assets = new JSONObject(data.toString("UTF-8")).getJSONArray("assets");
        Pattern name = Pattern.compile(Pattern.quote(pkg)+"-([0-9]+)-([0-9]+(?:\\.[0-9]+)*)\\.apk");
        for (int i=0;i<assets.length();i++) {
            JSONObject asset = assets.getJSONObject(i);
            Matcher match = name.matcher(asset.getString("name"));
            if (match.matches()) return new Release(match,asset);
        }
        throw new Problem("最新发布中没有这个应用的独立安装包，请稍后再试。");
    }

    @SuppressWarnings("deprecation")
    static long versionCode(PackageInfo info) {
        return Build.VERSION.SDK_INT>=28 ? info.getLongVersionCode() : info.versionCode;
    }

    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo info) {
        if (Build.VERSION.SDK_INT>=28)
            return info.signingInfo==null ? null : info.signingInfo.getApkContentsSigners();
        return info.signatures;
    }

    private void verify(Context context, File apk) throws Exception {
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        try (FileInputStream in=new FileInputStream(apk)) {
            byte[] buf=new byte[65536];
            for(int n;(n=in.read(buf))!=-1;) hash.update(buf,0,n);
        }
        StringBuilder hex=new StringBuilder();
        for(byte b:hash.digest()) hex.append(String.format("%02x",b & 255));
        if (apk.length()!=bytes || !hex.toString().equals(digest))
            throw new Problem("安装包不完整或校验失败，已停止安装。");
        PackageManager pm=context.getPackageManager();
        int flags=Build.VERSION.SDK_INT>=28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo installed=pm.getPackageInfo(context.getPackageName(),flags);
        PackageInfo candidate=pm.getPackageArchiveInfo(apk.getAbsolutePath(),flags);
        if (candidate==null || !installed.packageName.equals(candidate.packageName)
                || versionCode(candidate)!=code || !version.equals(candidate.versionName)
                || code<=versionCode(installed) || signers(candidate)==null || signers(candidate).length==0
                || !Arrays.equals(signers(installed),signers(candidate)))
            throw new Problem("包名、版本或签名不匹配，已拒绝安装。请勿卸载旧版。");
    }

    void download(Context context, String token, IntConsumer progress) throws Exception {
        File target=ApkProvider.apk(context,digest);
        File[] old=context.getCacheDir().listFiles((dir,name)->name.matches("update-[a-f0-9]{64}[.]apk"));
        if(old!=null) for(File file:old) if(!file.equals(target)) file.delete();
        if (target.isFile()) {
            try { verify(context,target); return; }
            catch (Problem badCache) { target.delete(); }
        }
        File tmp=File.createTempFile("update-", ".apk",context.getCacheDir());
        try {
            HttpURLConnection c=open("assets/"+id,token,true);
            try (InputStream in=c.getInputStream(); FileOutputStream out=new FileOutputStream(tmp)) {
                byte[] buf=new byte[65536];
                int total=0, last=-1;
                for (int n;(n=in.read(buf))!=-1;) {
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                    total+=n;
                    if(total>bytes) throw new Problem("下载大小异常，已取消。");
                    out.write(buf,0,n);
                    int percent=(int)(100L*total/bytes);
                    if (last!=percent) { progress.accept(percent); last=percent; }
                }
            } finally { c.disconnect(); }
            verify(context,tmp);
            if (!tmp.renameTo(target)) throw new Problem("保存失败，请检查存储空间。");
        } finally { tmp.delete(); }
    }
}
