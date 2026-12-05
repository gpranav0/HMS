package hms;

import java.util.Arrays;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;

@SpringBootApplication
public class HmsApplication {
    public static void main(String[] args) {
        boolean console = Arrays.asList(args).contains("--console");
        var app = new SpringApplicationBuilder(HmsApplication.class);
        if (console) {
            try (var context = app.web(WebApplicationType.NONE).run(args)) {
                context.getBean(HmsConsole.class).run();
            }
        } else {
            app.run(args);
        }
    }
}
