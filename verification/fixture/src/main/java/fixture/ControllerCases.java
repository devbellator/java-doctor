package fixture;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.security.Principal;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.annotation.RequestScope;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.WebRequest;

public final class ControllerCases {
    @RestController
    static class DefaultSingleton {
        private Principal currentUser;
        private WebRequest currentRequest;
        private volatile String banner;
        private static Principal sharedUser;

        @GetMapping("/unsafe-principal")
        void principal(Principal principal) {
            this.currentUser = principal; // expect SpringRequestDataInSingletonField
        }

        @GetMapping("/unsafe-request")
        void request(NativeWebRequest request) {
            this.currentRequest = request; // expect SpringRequestDataInSingletonField
        }

        @GetMapping("/unsafe-implicit")
        void implicit(Principal principal) {
            currentUser = principal; // expect SpringRequestDataInSingletonField
        }

        @GetMapping("/local")
        void shadow(Principal principal) {
            Principal currentUser = null; // expect UnusedLocalVariable
            currentUser = principal;
        }

        @GetMapping("/other")
        void other(Principal principal, DefaultSingleton other) {
            other.currentUser = principal;
        }

        @PostMapping("/banner")
        void setBanner(@RequestBody String banner) {
            this.banner = banner;
        }

        @GetMapping("/banner")
        String getBanner() {
            return banner;
        }

        @GetMapping("/static")
        void staticField(Principal principal) {
            sharedUser = principal;
        }

        void helper(Principal principal) {
            this.currentUser = principal;
        }
    }

    @Controller
    @Scope("singleton")
    static class ExplicitSingleton {
        private Principal user;

        @GetMapping("/explicit")
        void handle(Principal principal) {
            user = principal; // expect SpringRequestDataInSingletonField
        }
    }

    @RestController
    @RequestScope
    static class PerRequest {
        private Principal user;

        @GetMapping("/request")
        void handle(Principal principal) {
            user = principal;
        }
    }

    @RestController
    @Scope("prototype")
    static class Prototype {
        private Principal user;

        @GetMapping("/prototype")
        void handle(Principal principal) {
            user = principal;
        }
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Scope("session")
    @interface CustomSessionScope { }

    @RestController
    @CustomSessionScope
    static class ComposedScope {
        private Principal user;

        @GetMapping("/session")
        void handle(Principal principal) {
            user = principal;
        }
    }

    static class PlainClass {
        private Principal user;

        @GetMapping("/plain")
        void handle(Principal principal) {
            user = principal;
        }
    }
}
