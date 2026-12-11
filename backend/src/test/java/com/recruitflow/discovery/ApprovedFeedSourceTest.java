package com.recruitflow.discovery;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class ApprovedFeedSourceTest{
 @Test void fixedHttpsEndpointOnly(){
  assertThat(ApprovedFeedSource.validate("https://provider.example.org/jobs").getHost()).isEqualTo("provider.example.org");
  for(String url:java.util.List.of("http://provider.example.org/jobs","https://localhost/jobs","https://127.0.0.1/jobs","https://user@provider.example.org/jobs","https://provider.example.org/jobs?redirect=x"))
   assertThatThrownBy(()->ApprovedFeedSource.validate(url)).isInstanceOf(IllegalStateException.class);
 }
}
