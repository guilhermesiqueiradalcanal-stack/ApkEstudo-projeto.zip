package br.com.apkestudo;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import android.database.Cursor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.jf.dexlib2.DexFileFactory;
import org.jf.dexlib2.iface.DexFile;
import org.jf.baksmali.Baksmali;
import org.jf.baksmali.BaksmaliOptions;
import org.jf.dexlib2.Opcodes;
import org.jf.dexlib2.iface.ClassDef;

public class MainActivity extends Activity {
    private LinearLayout root, list;
    private final ArrayList<ApplicationInfo> apps = new ArrayList<>();
    private static final int PICK_APK = 41, CREATE_ZIP = 42;
    private File prepared;
    private String pendingName = "app-estudado.zip";

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        root = new LinearLayout(this); root.setOrientation(1); root.setPadding(24,24,24,24); root.setBackgroundColor(0xfff5f7fb);
        TextView title = new TextView(this); title.setText("APK ESTUDO"); title.setTextSize(25); title.setTextColor(0xff102044); title.setTypeface(null,1); root.addView(title);
        TextView desc = new TextView(this); desc.setText("Selecione um aplicativo instalado para exportar o conteúdo técnico do APK. Também é possível escolher um arquivo .apk manualmente.\n\nA extração é local: nada é enviado para a internet."); desc.setTextSize(14); desc.setTextColor(0xff333333); desc.setPadding(0,12,0,16); root.addView(desc);
        Button file = new Button(this); file.setText("SELECIONAR ARQUIVO APK"); file.setOnClickListener(v -> pickApk()); root.addView(file);
        TextView sub = new TextView(this); sub.setText("APLICATIVOS INSTALADOS"); sub.setTextColor(0xff102044); sub.setTypeface(null,1); sub.setPadding(0,20,0,8); root.addView(sub);
        ScrollView scroll = new ScrollView(this); list = new LinearLayout(this); list.setOrientation(1); scroll.addView(list); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root); loadApps();
    }

    private void loadApps() {
        PackageManager pm = getPackageManager();
        Intent launch = new Intent(Intent.ACTION_MAIN, null); launch.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> found = pm.queryIntentActivities(launch, 0);
        Collections.sort(found, (a,b) -> String.valueOf(a.loadLabel(pm)).compareToIgnoreCase(String.valueOf(b.loadLabel(pm))));
        for (ResolveInfo r : found) {
            ApplicationInfo ai = r.activityInfo.applicationInfo;
            if (ai.packageName.equals(getPackageName())) continue;
            boolean already=false; for(ApplicationInfo existing:apps) if(existing.packageName.equals(ai.packageName)){already=true;break;}
            if(already) continue;
            apps.add(ai);
            Button btn = new Button(this); btn.setText(r.loadLabel(pm) + "\n" + ai.packageName); btn.setAllCaps(false);
            btn.setOnClickListener(v -> exportInstalled(ai)); list.addView(btn);
        }
        if (apps.isEmpty()) { TextView t = new TextView(this); t.setText("Nenhum aplicativo encontrado."); list.addView(t); }
    }

    private void pickApk() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("application/vnd.android.package-archive"); i.addCategory(Intent.CATEGORY_OPENABLE); startActivityForResult(i,PICK_APK);
    }

    private void exportInstalled(ApplicationInfo ai) {
        try {
            File apk = new File(ai.sourceDir);
            if (!apk.canRead()) { Toast.makeText(this,"O Android bloqueou a leitura direta. Selecione o APK manualmente pelo botão acima.",Toast.LENGTH_LONG).show(); return; }
            pendingName = safe(ai.packageName) + "-extraido.zip";
            prepare(apk);
        } catch (Exception e) { error(e); }
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == PICK_APK) {
            try {
                Uri uri=data.getData(); getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);
                File tmp=new File(getCacheDir(),"picked.apk");
                try(InputStream in=getContentResolver().openInputStream(uri); OutputStream out=new FileOutputStream(tmp)){ copy(in,out); }
                pendingName = "apk-selecionado-extraido.zip"; prepare(tmp);
            } catch(Exception e){ error(e); }
        } else if(requestCode == CREATE_ZIP) {
            try(OutputStream out=getContentResolver().openOutputStream(data.getData()); InputStream in=new FileInputStream(prepared)){ copy(in,out); Toast.makeText(this,"Exportação concluída.",Toast.LENGTH_LONG).show(); }
            catch(Exception e){ error(e); }
        }
    }

    private void prepare(File apk) throws Exception {
        File out = new File(getCacheDir(),"export.zip");
        File oldSmali=new File(getCacheDir(),"smali-out"); deleteTree(oldSmali);
        try(ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(out))); ZipFile source=new ZipFile(apk)) {
            Enumeration<? extends ZipEntry> entries=source.entries();
            while(entries.hasMoreElements()) {
                ZipEntry e=entries.nextElement(); if(e.isDirectory()) continue;
                String name=e.getName(); zip.putNextEntry(new ZipEntry("apk/"+name));
                try(InputStream in=source.getInputStream(e)){ copy(in,zip); } zip.closeEntry();
            }
            zip.putNextEntry(new ZipEntry("LEIA-ME.txt"));
            zip.write(("APK Estudo - exportação técnica\n\n"+
              "apk/: arquivos originais do pacote, incluindo classes*.dex, AndroidManifest.xml e resources.arsc.\n"+
              "smali/: descompilação do bytecode DEX em Smali, quando disponível.\n\n"+
              "IMPORTANTE: DEX/Smali não é o projeto-fonte original em Java/Kotlin. Nomes e comentários podem ter sido removidos pelo compilador/ofuscador. Bibliotecas nativas .so não são convertidas em código-fonte.\n").getBytes("UTF-8")); zip.closeEntry();
            int dexCount=0;
            for(int n=1;n<100;n++) {
                String dexName=n==1?"classes.dex":"classes"+n+".dex";
                ZipEntry de=source.getEntry(dexName); if(de==null) { if(n==1) continue; else break; }
                File dexTmp=new File(getCacheDir(),dexName);
                try(InputStream in=source.getInputStream(de); OutputStream os=new FileOutputStream(dexTmp)){copy(in,os);}
                try {
                    DexFile dex=DexFileFactory.loadDexFile(dexTmp, Opcodes.getDefault());
                    for(ClassDef c:dex.getClasses()) {
                        String desc=c.getType(); String path="smali/"+desc.substring(1,desc.length()-1).replace('.','/')+".smali";
                        File smali=new File(getCacheDir(),"smali-out"); smali.mkdirs();
                        BaksmaliOptions opts=new BaksmaliOptions();
                        Baksmali.disassembleDexFile(dex,smali,1,opts);
                        break;
                    }
                    dexCount++;
                } catch(Exception ignored) {}
                dexTmp.delete();
            }
            File smaliDir=new File(getCacheDir(),"smali-out");
            if(smaliDir.exists()) addDirectory(zip,smaliDir,"smali");
            zip.putNextEntry(new ZipEntry("INFO.txt")); zip.write(("Arquivos DEX encontrados e processados: "+dexCount+"\nSe smali/ estiver vazio, o DEX pode não ter sido compatível com o desassemblador.\n").getBytes("UTF-8")); zip.closeEntry();
        }
        prepared=out;
        Intent create=new Intent(Intent.ACTION_CREATE_DOCUMENT); create.setType("application/zip"); create.addCategory(Intent.CATEGORY_OPENABLE); create.putExtra(Intent.EXTRA_TITLE,pendingName); startActivityForResult(create,CREATE_ZIP);
    }

    private void deleteTree(File f){ if(!f.exists())return; if(f.isDirectory()){File[] children=f.listFiles();if(children!=null)for(File c:children)deleteTree(c);} f.delete(); }
    private void addDirectory(ZipOutputStream zip,File dir,String base)throws IOException {
        File[] fs=dir.listFiles(); if(fs==null)return;
        for(File f:fs){ String p=base+"/"+f.getName(); if(f.isDirectory())addDirectory(zip,f,p); else {zip.putNextEntry(new ZipEntry(p));try(InputStream in=new FileInputStream(f)){copy(in,zip);}zip.closeEntry();} }
    }
    private void copy(InputStream in,OutputStream out)throws IOException { byte[] b=new byte[8192]; int n; while((n=in.read(b))!=-1)out.write(b,0,n); }
    private String safe(String s){return s.replaceAll("[^A-Za-z0-9._-]","_");}
    private void error(Exception e){Toast.makeText(this,"Erro: "+e.getMessage(),Toast.LENGTH_LONG).show();}
}
