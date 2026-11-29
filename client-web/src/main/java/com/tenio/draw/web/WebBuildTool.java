package com.tenio.draw.web;

import com.badlogic.gdx.Files.FileType;
import com.github.xpenatan.gdx.teavm.backends.shared.config.AssetFileHandle;
import com.github.xpenatan.gdx.teavm.backends.shared.config.builder.TeaBuilder;
import com.github.xpenatan.gdx.teavm.backends.web.config.backend.WebBackend;
import java.io.File;
import org.teavm.vm.TeaVMOptimizationLevel;

/**
 * Compiles the shared LibGDX + TeaVM Web client into a static browser bundle under
 * {@code client-web/target/webapp/}.
 */
public final class WebBuildTool {

  private WebBuildTool() {
  }

  public static void main(String[] args) {
    String outPath = (args != null && args.length > 0) ? args[0] : "client-web/target/webapp";
    File outDir = new File(outPath);

    WebBackend webBackend = new WebBackend()
        .setHtmlTitle("TenIO Collaborative Draw (Web)")
        .setGenerateIndexHtml(true)
        .setWebAssembly(false)
        .setStartJettyAfterBuild(false);

    new TeaBuilder(webBackend)
        .setMainClass(WebLauncher.class.getName())
        .addAssets(new AssetFileHandle("com/badlogic/gdx/utils/lsans-15.fnt", FileType.Classpath))
        .addAssets(new AssetFileHandle("com/badlogic/gdx/utils/lsans-15.png", FileType.Classpath))
        .setObfuscated(false)
        .setOptimizationLevel(TeaVMOptimizationLevel.SIMPLE)
        .build(outDir);
  }
}
