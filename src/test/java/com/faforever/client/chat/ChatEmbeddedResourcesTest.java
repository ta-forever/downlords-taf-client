package com.faforever.client.chat;

import org.junit.Test;
import org.springframework.core.io.ClassPathResource;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.util.Base64;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.hamcrest.CoreMatchers.startsWith;
import static org.hamcrest.MatcherAssert.assertThat;

/**
 * The WebView of JavaFX 21 does not load scripts and images from a JAR or a file into the chat page, on any system. It
 * does so silently: no message text, no flags. They must therefore be part of the page.
 */
public class ChatEmbeddedResourcesTest {

  @Test
  public void scriptsArePutIntoThePage() throws Exception {
    String html = AbstractChatTabController.insertScript(
        "<script src=\"{chat-container-js}\"></script>", "{chat-container-js}", new ClassPathResource("/js/chat_container.js"));

    assertThat(html, containsString("function updateUserMessageColor"));
    assertThat(html, not(containsString("src=")));
  }

  @Test
  public void localImagesBecomeDataUris() {
    String url = getClass().getResource("/images/flags/au.png").toExternalForm();

    assertThat(AbstractChatTabController.embedLocalImage(url), startsWith("data:image/png;base64,"));
  }

  @Test
  public void bigImagesAreScaledDown() throws Exception {
    String url = getClass().getResource("/theme/images/medals/top_fragger.png").toExternalForm();

    String dataUri = AbstractChatTabController.embedLocalImage(url);

    byte[] bytes = Base64.getDecoder().decode(dataUri.substring(dataUri.indexOf(',') + 1));
    assertThat(ImageIO.read(new ByteArrayInputStream(bytes)).getHeight(), is(120));
    assertThat(bytes.length < 50_000, is(true));
  }

  @Test
  public void otherImageAddressesAreKept() {
    assertThat(AbstractChatTabController.embedLocalImage("https://example.com/a.png"), is("https://example.com/a.png"));
    assertThat(AbstractChatTabController.embedLocalImage(""), is(""));
    assertThat(AbstractChatTabController.embedLocalImage(null), is(""));
  }

  @Test
  public void missingLocalImageIsLeftOut() {
    assertThat(AbstractChatTabController.embedLocalImage("file:/does/not/exist.png"), is(""));
  }
}
