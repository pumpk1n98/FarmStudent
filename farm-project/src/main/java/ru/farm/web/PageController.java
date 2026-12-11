package ru.farm.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PageController {
    @GetMapping({"/", "/login"})
    public String login() { return "forward:/login.html"; }
    @GetMapping("/dashboard")
    public String dashboard() { return "forward:/dashboard.html"; }
    @GetMapping("/fields")
    public String fields() { return "forward:/fields.html"; }
    @GetMapping("/fields/{id}")
    public String fieldCard() { return "forward:/field.html"; }
    @GetMapping("/my-fields")
    public String myFields() { return "forward:/my-fields.html"; }
    @GetMapping("/users")
    public String users() { return "forward:/users.html"; }
    @GetMapping("/account")
    public String account() { return "forward:/account.html"; }
    @GetMapping("/about")
    public String about() { return "forward:/about.html"; }
}
