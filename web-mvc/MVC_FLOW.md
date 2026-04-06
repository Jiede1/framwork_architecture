# MVC Flow Notes

This document explains how the `web-mvc` project works from startup to request handling.
It is intentionally detailed and tied to the exact code in this project.

## 1. What This Project Is

This project is a small custom MVC framework built on top of Servlet.

It is not plain "one Servlet per page".
Instead, it introduces these layers:

- `framework/`
  The mini MVC framework itself.
- `controller/`
  Business handlers such as `IndexController` and `UserController`.
- `bean/`
  Data objects such as `User` and `SignInBean`.
- `WEB-INF/templates/`
  Pebble templates used as views.
- `static/`
  Static resources such as CSS and JavaScript.

The core idea is:

1. A single front controller receives requests.
2. It decides which controller method should handle the request.
3. It prepares method arguments automatically.
4. It invokes the controller method by reflection.
5. It renders the returned `ModelAndView`.

This is the same high-level idea used by frameworks such as Spring MVC.

## 2. Entry Point: `Main`

File:

- `src/main/java/com/itranswarp/learnjava/Main.java`

`Main` starts embedded Tomcat:

```java
Tomcat tomcat = new Tomcat();
tomcat.setPort(Integer.getInteger("port", 8080));
tomcat.getConnector();
Context ctx = tomcat.addWebapp("", new File("src/main/webapp").getAbsolutePath());
ctx.setParentClassLoader(Main.class.getClassLoader());
WebResourceRoot resources = new StandardRoot(ctx);
resources.addPreResources(new DirResourceSet(resources, "/WEB-INF/classes", new File("target/classes").getAbsolutePath(), "/"));
ctx.setResources(resources);
tomcat.start();
tomcat.getServer().await();
```

What this means:

- Start Tomcat on port `8080` by default.
- Mount the current project as the web application.
- Expose `target/classes` as `/WEB-INF/classes`.
- Wait forever for HTTP requests.

This means the project is started as a normal Java application, but it behaves like a web app.

## 3. The Front Controller: `DispatcherServlet`

File:

- `src/main/java/com/itranswarp/learnjava/framework/DispatcherServlet.java`

This is the most important class.

It is mapped like this:

```java
@WebServlet(urlPatterns = "/")
public class DispatcherServlet extends HttpServlet
```

This means requests are routed into one central servlet.

The purpose of this class is:

- scan controller classes,
- register routes,
- receive requests,
- find the correct method,
- build arguments,
- invoke the method,
- render the response.

This is the "front controller" pattern.

## 4. Startup Registration: How Routes Are Built

When Tomcat creates the servlet, it calls:

```java
public void init() throws ServletException
```

Inside `init()`:

### 4.1 Create JSON mapper

```java
ObjectMapper objectMapper = new ObjectMapper();
objectMapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
```

This `ObjectMapper` is later used by `PostDispatcher` to convert JSON request bodies into Java objects.

### 4.2 Define controller classes

```java
private List<Class<?>> controllers = List.of(IndexController.class, UserController.class);
```

This project does not auto-scan packages.
It manually declares which controller classes belong to the application.

### 4.3 Create controller instances by reflection

For each class:

```java
Object controllerInstance = controllerClass.getConstructor().newInstance();
```

This is reflection.
It means:

- get the public no-arg constructor,
- create an instance at runtime.

Equivalent non-reflection code would be:

```java
new IndexController()
new UserController()
```

but here the framework does it generically.

### 4.4 Scan methods by reflection

```java
for (Method method : controllerClass.getMethods())
```

This iterates over every public method.

For each method, the framework checks:

```java
method.getAnnotation(GetMapping.class)
method.getAnnotation(PostMapping.class)
```

Important:

- `method.getAnnotation(PostMapping.class)` returns the annotation instance if present.
- It returns `null` if the method is not annotated with `@PostMapping`.

Example:

```java
@PostMapping("/signin")
public ModelAndView doSignin(...)
```

Then:

```java
method.getAnnotation(PostMapping.class)
```

returns a `PostMapping` annotation object.

And:

```java
method.getAnnotation(PostMapping.class).value()
```

returns:

```java
"/signin"
```

### 4.5 Register GET routes

If a method has `@GetMapping`, the framework:

1. checks return type,
2. checks allowed parameter types,
3. reads parameter names,
4. reads the route path,
5. stores a `GetDispatcher`.

The path registration code is:

```java
String path = method.getAnnotation(GetMapping.class).value();
this.getMappings.put(path, new GetDispatcher(controllerInstance, method, parameterNames, method.getParameterTypes()));
```

So `getMappings` becomes:

- path -> `GetDispatcher`

### 4.6 Register POST routes

If a method has `@PostMapping`, the framework:

1. checks return type,
2. checks parameter types,
3. detects which parameter should be treated as request body,
4. stores a `PostDispatcher`.

The registration code is:

```java
String path = method.getAnnotation(PostMapping.class).value();
this.postMappings.put(path, new PostDispatcher(controllerInstance, method, method.getParameterTypes(), objectMapper));
```

So `postMappings` becomes:

- path -> `PostDispatcher`

## 5. What Is Stored in `getMappings` and `postMappings`

The project now exposes `/debug/mappings` so you can inspect the registered mappings.

The data structure is:

- `Map<String, GetDispatcher> getMappings`
- `Map<String, PostDispatcher> postMappings`

Each `GetDispatcher` stores:

- `instance`
  The controller instance.
- `method`
  The reflected Java method.
- `parameterNames`
  The Java parameter names, such as `name`.
- `parameterClasses`
  The Java parameter types, such as `String.class`.

Each `PostDispatcher` stores:

- `instance`
  The controller instance.
- `method`
  The reflected Java method.
- `parameterClasses`
  The Java parameter types.
- `objectMapper`
  The JSON mapper used to build Java objects from request body data.

This is why `PostDispatcher` contains an `objectMapper` member:

- POST requests in this project use JSON body data.
- The framework must deserialize JSON into Java objects such as `SignInBean`.

The actual conversion happens here:

```java
arguments[i] = this.objectMapper.readValue(reader, parameterClass);
```

## 6. Why `-parameters` Is Required

In `pom.xml`, the compiler is configured with:

```xml
<arg>-parameters</arg>
```

This is needed because the framework reads Java parameter names at runtime:

```java
String[] parameterNames = Arrays.stream(method.getParameters()).map(p -> p.getName()).toArray(String[]::new);
```

Without `-parameters`, Java may only expose names like:

- `arg0`
- `arg1`

instead of the real names written in source code.

This matters for methods like:

```java
public ModelAndView hello(String name)
```

The framework needs the actual name `name` so it can read:

```text
/hello?name=Bob
```

## 7. Request Processing Flow

### 7.1 GET requests

When a GET request arrives:

```java
protected void doGet(HttpServletRequest req, HttpServletResponse resp)
```

the servlet calls:

```java
process(req, resp, this.getMappings);
```

### 7.2 POST requests

When a POST request arrives:

```java
protected void doPost(HttpServletRequest req, HttpServletResponse resp)
```

the servlet calls:

```java
process(req, resp, this.postMappings);
```

### 7.3 Shared `process()` logic

Inside `process()`:

1. Determine the application path:

```java
String path = req.getRequestURI().substring(req.getContextPath().length());
```

2. Lookup dispatcher:

```java
AbstractDispatcher dispatcher = dispatcherMap.get(path);
```

3. If not found, send 404.

4. If found, invoke it:

```java
mv = dispatcher.invoke(req, resp);
```

5. If the result is `null`, stop.

6. If the view starts with `redirect:`, send redirect.

7. Otherwise render the template using `ViewEngine`.

## 8. How `GetDispatcher` Works

Class:

- `GetDispatcher`

This class knows:

- which controller instance to use,
- which method to call,
- what parameter names exist,
- what parameter types exist.

Its main job is to build the `arguments[]` array before invoking the method.

Example:

```java
public ModelAndView hello(String name)
```

If the request is:

```text
GET /hello?name=Bob
```

the framework will build:

```java
arguments[0] = "Bob"
```

If the method expects:

- `HttpServletRequest`, it passes `request`
- `HttpServletResponse`, it passes `response`
- `HttpSession`, it passes `request.getSession()`
- `int`, `long`, `boolean`, `String`, it reads query parameters

Then it invokes:

```java
this.method.invoke(this.instance, arguments);
```

This is reflection-based method invocation.

Equivalent normal code would be:

```java
indexController.hello("Bob");
```

but here the framework does it dynamically.

## 9. How `PostDispatcher` Works

Class:

- `PostDispatcher`

This is similar to `GetDispatcher`, but designed for POST.

Its special rule is:

- request body is JSON,
- non-servlet parameters are treated as body objects.

Example controller method:

```java
public ModelAndView doSignin(SignInBean bean, HttpServletResponse response, HttpSession session)
```

Frontend sends:

```json
{"email":"bob@example.com","password":"bob123"}
```

Then `PostDispatcher` does:

```java
BufferedReader reader = request.getReader();
arguments[i] = this.objectMapper.readValue(reader, parameterClass);
```

So Jackson creates a `SignInBean`.

This means the framework is effectively doing something equivalent to:

```java
SignInBean bean = new SignInBean();
bean.email = "...";
bean.password = "...";
```

but automatically.

## 10. `SignInBean`: How It Is Created

File:

- `src/main/java/com/itranswarp/learnjava/bean/SignInBean.java`

```java
public class SignInBean {
    public String email;
    public String password;
}
```

This bean is not manually created inside `UserController`.

It is created indirectly by Jackson in `PostDispatcher.invoke()`.

So the full chain is:

1. Browser sends JSON to `/signin`
2. `DispatcherServlet` finds `PostDispatcher`
3. `PostDispatcher` sees a non-servlet parameter type `SignInBean`
4. `ObjectMapper` parses JSON into `SignInBean`
5. Controller receives a fully built bean

## 11. Controllers

### 11.1 `IndexController`

File:

- `src/main/java/com/itranswarp/learnjava/controller/IndexController.java`

This handles:

- `GET /`
- `GET /hello`

Example:

```java
@GetMapping("/hello")
public ModelAndView hello(String name) {
    if (name == null) {
        name = "World";
    }
    return new ModelAndView("/hello.html", "name", name);
}
```

This means:

- use template `/hello.html`
- put `name` into the model

### 11.2 `UserController`

File:

- `src/main/java/com/itranswarp/learnjava/controller/UserController.java`

This handles:

- `GET /signin`
- `POST /signin`
- `GET /signout`
- `GET /user/profile`

Examples:

#### GET `/signin`

```java
@GetMapping("/signin")
public ModelAndView signin() {
    return new ModelAndView("/signin.html");
}
```

This only selects the signin template.

#### POST `/signin`

```java
@PostMapping("/signin")
public ModelAndView doSignin(SignInBean bean, HttpServletResponse response, HttpSession session) throws IOException
```

This receives:

- `bean` from JSON body,
- `response` from the servlet container,
- `session` from the servlet container.

If login succeeds:

- put user in session,
- write JSON response manually,
- return `null`.

Returning `null` means:

- controller already handled the response body,
- framework should not render a view.

#### GET `/signout`

```java
return new ModelAndView("redirect:/");
```

This tells the framework to send a redirect.

#### GET `/user/profile`

If no user in session:

```java
return new ModelAndView("redirect:/signin");
```

If user exists:

```java
return new ModelAndView("/profile.html", "user", user);
```

## 12. What `ModelAndView` Means

File:

- `src/main/java/com/itranswarp/learnjava/framework/ModelAndView.java`

It contains:

- `view`
  Which template should be rendered.
- `model`
  Which data should be exposed to that template.

Example:

```java
return new ModelAndView("/profile.html", "user", user);
```

means:

- render `/profile.html`
- give template access to:

```java
model = { "user" -> user }
```

The `model` is a `Map<String, Object>`.
You can think of it as:

- variable name -> variable value

## 13. How `ViewEngine` Uses `ModelAndView`

File:

- `src/main/java/com/itranswarp/learnjava/framework/ViewEngine.java`

Core code:

```java
PebbleTemplate template = this.engine.getTemplate(mv.view);
template.evaluate(writer, mv.model);
```

This means:

1. Use `mv.view` to find a template file.
2. Use `mv.model` as the template variable map.
3. Render final HTML.

Example:

If:

```java
mv.view = "/hello.html"
mv.model = { "name" -> "Bob" }
```

and the template says:

```html
<h3>Hello, {{ name }}!</h3>
```

then final output becomes:

```html
<h3>Hello, Bob!</h3>
```

So the `model` is the data source, and `ViewEngine` injects that data into the template.

## 14. Why `signin.html` Is Reachable Even Though It Is in `WEB-INF`

Template file:

- `src/main/webapp/WEB-INF/templates/signin.html`

Browser does **not** request this file directly.

The browser requests:

```text
GET /signin
```

Then:

1. `DispatcherServlet` receives `/signin`
2. it finds `UserController.signin()`
3. that method returns `new ModelAndView("/signin.html")`
4. `ViewEngine` renders the template
5. rendered HTML is returned to browser

So `signin.html` is never opened directly by URL.

## 15. Static Files

File:

- `src/main/java/com/itranswarp/learnjava/framework/FileServlet.java`

This servlet handles:

- `/favicon.ico`
- `/static/*`

It maps URL paths to actual files under the web root and writes them to the response.

That is why templates can load:

- `/static/js/jquery.js`
- `/static/css/bootstrap.css`

## 16. Templates and Layout

Templates are in:

- `src/main/webapp/WEB-INF/templates/`

Pebble is used instead of JSP.

Example:

- `_base.html` is the shared layout
- `index.html`, `signin.html`, `profile.html`, `hello.html` extend it

This is a server-side template approach.

It separates:

- controller logic
- HTML rendering

This is a core MVC idea.

## 17. The Main Concepts Used by This Project

### MVC

- Model:
  `User`, `SignInBean`, plus model data inside `ModelAndView`
- View:
  Pebble templates
- Controller:
  `IndexController`, `UserController`

### Front Controller

All requests go through `DispatcherServlet`.

### Routing

Paths map to controller methods using:

- `@GetMapping`
- `@PostMapping`

### Reflection

The framework:

- creates controller instances,
- scans methods,
- reads annotations,
- reads parameter types,
- invokes methods dynamically.

### Parameter Binding

The framework automatically fills controller method parameters from:

- query string,
- servlet objects,
- session,
- JSON request body.

### Template Rendering

`ModelAndView` + `ViewEngine` render final HTML.

### Session-Based Authentication

Login stores a `User` in `HttpSession`.
Other pages read session to know whether user is signed in.

## 18. One Full Example: Clicking `Sign In`

1. User clicks the link in `_base.html`:

```html
<a href="/signin" class="btn btn-outline-primary">Sign In</a>
```

2. Browser sends:

```text
GET /signin
```

3. `DispatcherServlet.doGet()` calls:

```java
process(req, resp, this.getMappings);
```

4. `process()` extracts path:

```java
"/signin"
```

5. It looks up dispatcher in `getMappings`.

6. It calls:

```java
dispatcher.invoke(req, resp);
```

7. Reflection invokes:

```java
UserController.signin()
```

8. Controller returns:

```java
new ModelAndView("/signin.html")
```

9. `ViewEngine` renders template:

- `/WEB-INF/templates/signin.html`

10. Browser receives final HTML page.

## 19. One Full Example: Submitting the Login Form

1. Browser opens `/signin`
2. `signin.html` contains JavaScript:

```javascript
$.ajax({
  type: 'POST',
  url: '/signin',
  data: JSON.stringify(data),
  contentType: 'application/json',
  dataType: 'json'
});
```

3. Browser sends:

```text
POST /signin
Body: {"email":"...","password":"..."}
```

4. `DispatcherServlet.doPost()` calls:

```java
process(req, resp, this.postMappings);
```

5. `process()` finds `/signin` in `postMappings`

6. `PostDispatcher.invoke()` builds arguments:

- `SignInBean` from JSON body
- `HttpServletResponse`
- `HttpSession`

7. Reflection invokes:

```java
UserController.doSignin(bean, response, session)
```

8. Controller validates login

9. On success:

- store user into session,
- write JSON:

```json
{"result":true}
```

10. Controller returns `null`

11. Framework sees `mv == null` and stops

12. Browser JavaScript reads JSON and redirects to `/`

## 20. Summary

This project demonstrates how an MVC framework can be built on top of plain Servlet.

The important chain is:

1. startup scans controller classes,
2. annotations register routes,
3. mappings store dispatchers,
4. request path finds dispatcher,
5. dispatcher builds arguments,
6. reflection calls controller method,
7. controller returns `ModelAndView`,
8. view engine renders template.

If you understand:

- `DispatcherServlet`
- `GetDispatcher`
- `PostDispatcher`
- `ModelAndView`
- `ViewEngine`
- and `method.invoke(...)`

then you understand the core mechanism of this mini MVC framework.
