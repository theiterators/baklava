"use strict";(self.webpackChunkbaklava=self.webpackChunkbaklava||[]).push([["452"],{5741(e,s,t){t.r(s),t.d(s,{default:()=>x});var a=t(4848),r=t(5310),n=t(898),i=t(1085),o=t(2072),c=t(1113);let l="feature_xuHn";function d(){let{siteConfig:e}=(0,n.A)();return(0,a.jsx)("header",{className:"heroBanner_qdFl",children:(0,a.jsxs)("div",{className:"container",children:[(0,a.jsx)(o.A,{as:"h1",className:"heroTitle_qg2I",children:e.title}),(0,a.jsx)("p",{className:"heroSubtitle_jFu1",children:e.tagline}),(0,a.jsxs)("div",{className:"buttons_AeoN",children:[(0,a.jsx)(r.A,{className:"button button--primary button--lg",to:"/docs/intro",children:"Get Started"}),(0,a.jsx)(r.A,{className:"button button--outline button--lg",to:"https://github.com/theiterators/baklava",style:{marginLeft:"1rem"},children:"GitHub"})]})]})})}let u=`path("/users/{userId}")(
  supports(
    GET,
    pathParameters = p[Long]("userId"),
    summary = "Get user by ID",
    tags = Seq("Users")
  )(
    onRequest(pathParameters = 1L)
      .respondsWith[User](OK, description = "User found")
      .assert { ctx =>
        val response = ctx.performRequest(routes)
        response.body.name shouldBe "Alice"
      },
    onRequest(pathParameters = 999L)
      .respondsWith[ErrorResponse](NotFound, description = "User not found")
      .assert { ctx => ctx.performRequest(routes) }
  )
)`,h=`// project/plugins.sbt
addSbtPlugin("pl.iterators" % "baklava-sbt-plugin" % "1.1.1")

// build.sbt
libraryDependencies ++= Seq(
  "pl.iterators" %% "baklava-pekko-http" % "1.1.1" % Test,
  "pl.iterators" %% "baklava-scalatest"  % "1.1.1" % Test,
  "pl.iterators" %% "baklava-openapi"    % "1.1.1" % Test,
)`;function p(){return(0,a.jsx)("section",{className:"features_cAfv",children:(0,a.jsx)("div",{className:"container",children:(0,a.jsxs)("div",{className:"row",children:[(0,a.jsxs)("div",{className:l,children:[(0,a.jsx)(o.A,{as:"h3",children:"Tests = Documentation"}),(0,a.jsx)("p",{children:"Your routing tests define paths, methods, parameters, security, and response examples. Baklava captures all of this and generates documentation automatically. No separate spec files to maintain."})]}),(0,a.jsxs)("div",{className:l,children:[(0,a.jsx)(o.A,{as:"h3",children:"Multiple Output Formats"}),(0,a.jsxs)("p",{children:["Generate ",(0,a.jsx)("strong",{children:"OpenAPI 3.0"})," specs (with optional SwaggerUI), browsable ",(0,a.jsx)("strong",{children:"HTML pages"}),", or ",(0,a.jsx)("strong",{children:"TypeScript contracts"})," with ts-rest and Zod schemas. Add any format by adding a dependency \u2014 auto-discovered, zero config."]})]}),(0,a.jsxs)("div",{className:l,children:[(0,a.jsx)(o.A,{as:"h3",children:"Works With Your Stack"}),(0,a.jsx)("p",{children:"Pekko HTTP or http4s. ScalaTest, Specs2, or MUnit. Scala 2.13 or 3. Mix and match \u2014 Baklava adapts to your project, not the other way around."})]})]})})})}function m(){return(0,a.jsx)("section",{className:"codeSection_XWl9",children:(0,a.jsx)("div",{className:"container",children:(0,a.jsxs)("div",{className:"row",children:[(0,a.jsxs)("div",{className:"col col--6",children:[(0,a.jsx)(o.A,{as:"h2",children:"Write tests, get docs"}),(0,a.jsxs)("p",{children:["The Baklava DSL is a thin layer on top of your existing test framework. Define your API structure, write assertions, run ",(0,a.jsx)("code",{children:"sbt test"})," \u2014 documentation appears in ",(0,a.jsx)("code",{children:"target/baklava/"}),"."]}),(0,a.jsx)(c.A,{language:"scala",title:"build.sbt + project/plugins.sbt",children:h})]}),(0,a.jsx)("div",{className:"col col--6",children:(0,a.jsx)(c.A,{language:"scala",title:"UserSpec.scala",children:u})})]})})})}function x(){return(0,a.jsxs)(i.A,{title:"API docs from routing tests",description:"Generate OpenAPI, HTML Docs or TypeScript client contracts from Scala routing tests",children:[(0,a.jsx)(d,{}),(0,a.jsxs)("main",{children:[(0,a.jsx)(p,{}),(0,a.jsx)(m,{})]})]})}}}]);