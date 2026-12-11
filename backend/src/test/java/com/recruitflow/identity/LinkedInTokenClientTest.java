package com.recruitflow.identity;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import java.util.Set;
import static org.assertj.core.api.Assertions.*;
class LinkedInTokenClientTest {
 private final ObjectMapper json=new ObjectMapper();
 @Test void acceptsDocumentedBearerResponseAndLegacyMissingType(){
  for(String payload:java.util.List.of(
   "{\"access_token\":\"synthetic\",\"id_token\":\"signed-test-token\",\"token_type\":\"Bearer\",\"expires_in\":3600,\"scope\":\"openid profile email\"}",
   "{\"access_token\":\"synthetic\",\"id_token\":\"signed-test-token\",\"expires_in\":3600,\"scope\":\"openid,profile,email\"}")){
    var result=LinkedInTokenClient.parse(json.readTree(payload),Set.of("openid","profile","email"));
    assertThat(result.getAccessToken().getScopes()).containsExactlyInAnyOrder("openid","profile","email");
    assertThat(result.getAdditionalParameters()).containsEntry("id_token","signed-test-token");
  }
 }
 @Test void rejectsMissingIdTokenAndInvalidTokenType(){
  assertThatThrownBy(()->LinkedInTokenClient.parse(json.readTree("{\"access_token\":\"synthetic\",\"expires_in\":3600}"),Set.of("openid"))).isInstanceOf(OAuth2AuthorizationException.class);
  assertThatThrownBy(()->LinkedInTokenClient.parse(json.readTree("{\"access_token\":\"synthetic\",\"id_token\":\"test\",\"token_type\":\"other\",\"expires_in\":3600}"),Set.of("openid"))).isInstanceOf(OAuth2AuthorizationException.class);
 }
}
