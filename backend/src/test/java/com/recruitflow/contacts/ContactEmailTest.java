package com.recruitflow.contacts;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
class ContactEmailTest {
    @Test void syntaxAndCanonicalization(){
        assertThat(ContactEmail.canonical("Recruiting+Java@EXAMPLE.INVALID")).contains("recruiting+java@example.invalid");
        for(String bad:List.of("bad","a@@example.invalid","a..b@example.invalid",".a@example.invalid","a@-example.invalid","a@example.invalid.","a@example","a b@example.invalid","a@example.invalid\r\nBcc:x@example.invalid","Name <a@example.invalid>","a@example.invalid\r\n","\ta@example.invalid"))
            assertThat(ContactEmail.canonical(bad)).as(bad).isEmpty();
    }
}
