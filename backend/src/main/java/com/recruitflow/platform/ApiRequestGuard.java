package com.recruitflow.platform;

import com.recruitflow.identity.AuthSettings;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/** Defense in depth before session/CSRF checks. Never logs headers or bodies. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE+10)
public class ApiRequestGuard extends OncePerRequestFilter {
    static final int LIMIT=256*1024;
    static final int DOCUMENT_LIMIT=1536*1024;
    private final AuthSettings settings;
    public ApiRequestGuard(AuthSettings settings){this.settings=settings;}
    private void reject(HttpServletResponse response,int status,String title)throws IOException{
        response.setStatus(status);response.setContentType("application/problem+json");
        response.setHeader("Cache-Control","no-store");
        response.getWriter().write("{\"status\":"+status+",\"title\":\""+title+"\"}");
    }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)throws ServletException,IOException{
        if(!request.getRequestURI().startsWith(request.getContextPath()+"/api/")){
            chain.doFilter(request,response);return;
        }
        response.setHeader("Cache-Control","no-store");
        response.setHeader("Referrer-Policy","no-referrer");
        response.setHeader("X-Content-Type-Options","nosniff");
        if(Set.of("GET","HEAD","OPTIONS").contains(request.getMethod())){chain.doFilter(request,response);return;}
        String origin=request.getHeader("Origin");
        if((origin!=null&&!settings.baseUrl.equals(origin))||"cross-site".equalsIgnoreCase(request.getHeader("Sec-Fetch-Site"))){
            reject(response,403,"Origin not allowed");return;
        }
        String path=request.getRequestURI().substring(request.getContextPath().length());
        int limit="POST".equals(request.getMethod())&&path.matches("/api/v1/candidates/[0-9a-fA-F-]{36}/resumes/(?:import-document|[0-9a-fA-F-]{36}/layout-export)")?DOCUMENT_LIMIT:LIMIT;
        if(request.getContentLengthLong()>limit){reject(response,413,"Request too large");return;}
        // Bound chunked requests as well as Content-Length requests.
        byte[] body=request.getInputStream().readNBytes(limit+1);
        if(body.length>limit){reject(response,413,"Request too large");return;}
        if(body.length>0){
            String type=request.getContentType();
            if(type==null||!type.split(";",2)[0].trim().equalsIgnoreCase("application/json")){
                reject(response,415,"JSON body required");return;
            }
        }
        chain.doFilter(new Buffered(request,body),response);
    }
    private static final class Buffered extends HttpServletRequestWrapper {
        private final byte[] bytes;
        Buffered(HttpServletRequest req,byte[] bytes){super(req);this.bytes=bytes;}
        @Override public ServletInputStream getInputStream(){
            ByteArrayInputStream input=new ByteArrayInputStream(bytes);
            return new ServletInputStream(){
                @Override public int read(){return input.read();}
                @Override public int read(byte[] b,int off,int len){return input.read(b,off,len);}
                @Override public boolean isFinished(){return input.available()==0;}
                @Override public boolean isReady(){return true;}
                @Override public void setReadListener(ReadListener listener){throw new UnsupportedOperationException("Synchronous API");}
            };
        }
        @Override public BufferedReader getReader(){return new BufferedReader(new InputStreamReader(getInputStream(),StandardCharsets.UTF_8));}
    }
}
