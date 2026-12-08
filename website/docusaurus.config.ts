import {themes as prismThemes} from 'prism-react-renderer';
import type {Config} from '@docusaurus/types';
import type * as Preset from '@docusaurus/preset-classic';



const projectTitle = 'Baklava';
const organizationName = 'theiterators';
const editDocsUrl = 'https://github.com/theiterators/baklava/tree/master/docs/';
const docsPath = '../docs';
const navbarTitle = 'baklava';
const projectGitHubUrl = 'https://github.com/theiterators/baklava';

// This runs in Node.js - Don't use client-side code here (browser APIs, JSX...)

const config: Config = {
  title: 'Baklava',
  tagline: 'Turn your HTTP tests into OpenAPI, HTML docs, Postman collections, and typed TypeScript or Scala clients, for APIs you serve or consume.',
  favicon: 'https://raw.githubusercontent.com/theiterators/baklava/master/logo.png',

  // Future flags, see https://docusaurus.io/docs/api/docusaurus-config#future
  future: {
    v4: true, // Improve compatibility with the upcoming Docusaurus v4
  },

  // Set the production url of your site here
  url: 'https://www.iteratorshq.com',
  // Set the /<baseUrl>/ pathname under which your site is served
  // For GitHub pages deployment, it is often '/<projectName>/'
  baseUrl: '/open-source/baklava/',
  // GitHub Pages serves every page with a trailing slash, so canonical tags and the sitemap use it too.
  trailingSlash: true,

  // GitHub pages deployment config.
  // If you aren't using GitHub pages, you don't need these.
  organizationName: 'theiterators', // Usually your GitHub org/user name.
  projectName: 'baklava', // Usually your repo name.

  // The site is built for www.iteratorshq.com/open-source/baklava/ and hosted on GitHub Pages, which
  // iteratorshq.com reads from. A visitor who opens the github.io address directly is sent to
  // the same page on iteratorshq.com.
  headTags: [
    {
      tagName: 'script',
      attributes: {},
      innerHTML:
        "if (location.hostname.endsWith('github.io')) { location.replace('https://www.iteratorshq.com/open-source' + location.pathname + location.search + location.hash); }",
    },
  ],

  onBrokenLinks: 'throw',
  onBrokenMarkdownLinks: 'warn',

  // Even if you don't use internationalization, you can use this field to set
  // useful metadata like html lang. For example, if your site is Chinese, you
  // may want to replace "en" with "zh-Hans".
  i18n: {
    defaultLocale: 'en',
    locales: ['en'],
  },

  presets: [
    [
      'classic',
      {
        docs: {
          sidebarPath: './sidebars.ts',
          // Please change this to your repo.
          // Remove this to remove the "edit this page" links.
          editUrl: editDocsUrl,
          path: docsPath
        },
        // The website has no blog; without this the preset publishes an empty /blog/ page.
        blog: false,
        theme: {
          customCss: './src/css/custom.css',
        },
      } satisfies Preset.Options,
    ],
  ],

  themeConfig: {
    // Replace with your project's social card
    image: 'img/social-card.png',
    metadata: [
      {property: 'og:type', content: 'website'},
      {property: 'og:site_name', content: 'Baklava'},
      {property: 'og:image:width', content: '1280'},
      {property: 'og:image:height', content: '640'},
      {property: 'og:image:alt', content: 'Baklava by Iterators. Your HTTP tests write the API docs and the typed clients.'},
      {name: 'twitter:image:alt', content: 'Baklava by Iterators. Your HTTP tests write the API docs and the typed clients.'},
      {name: 'twitter:site', content: '@iteratorshq'},
    ],
    navbar: {
      title: 'Baklava',
      logo: {
        alt: 'Baklava',
        src: 'https://raw.githubusercontent.com/theiterators/baklava/master/logo.png',
      },
      items: [
        {
          type: 'docSidebar',
          sidebarId: 'tutorialSidebar',
          position: 'left',
          label: 'Docs',
        },
        {
          href: 'https://www.iteratorshq.com/open-source/',
          label: 'Iterators open source',
          position: 'right',
        },
        {
          href: 'https://github.com/theiterators/baklava',
          label: 'GitHub',
          position: 'right',
        },
      ],
    },
    footer: {
      style: 'dark',
      links: [
        {
          title: 'Docs',
          items: [
            {
              label: 'Introduction',
              to: '/',
            },
          ],
        },
        {
          title: 'Community',
          items: [
            {
              label: 'Twitter',
              href: 'https://twitter.com/iteratorshq',
            },
            {
              label: 'GitHub',
              href: projectGitHubUrl,
            }
          ],
        },
        {
          title: 'More',
          items: [
            {
              label: 'GitHub',
              href: 'https://github.com/theiterators/baklava',
            },
            {
              label: 'Maven Central',
              href: 'https://central.sonatype.com/namespace/pl.iterators',
            },
            {
              label: 'Iterators open source',
              href: 'https://www.iteratorshq.com/open-source/',
            },
            {
              label: 'Work with Iterators',
              href: 'https://www.iteratorshq.com/contact/',
            },
          ],
        },
      ],
      copyright: `Copyright © ${new Date().getFullYear()} <a href="https://www.iteratorshq.com">Iterators</a> sp. z o.o.`,
    },
    prism: {
      theme: prismThemes.github,
      darkTheme: prismThemes.dracula,
      additionalLanguages: ['java', 'scala', 'bash'],
    },
  } satisfies Preset.ThemeConfig,
};

export default config;
