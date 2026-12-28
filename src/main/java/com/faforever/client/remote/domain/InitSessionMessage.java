package com.faforever.client.remote.domain;

import com.faforever.client.util.ClientUserAgent;

public class InitSessionMessage extends ClientMessage {

  private String version;
  private String userAgent;

  public InitSessionMessage(String version) {
    super(ClientMessageType.ASK_SESSION);
    this.version = version;
    this.userAgent = ClientUserAgent.create(version);
  }

  public String getUserAgent() {
    return userAgent;
  }

  public String getVersion() {
    return version;
  }

  public void setVersion(String version) {
    this.version = version;
  }
}
