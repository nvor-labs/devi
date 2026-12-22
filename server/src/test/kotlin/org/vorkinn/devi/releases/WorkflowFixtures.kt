package org.vorkinn.devi.releases

/** As countdown's: a pushed tag is all that starts it. */
val TAG_RELEASE =
    """
    name: Release

    # Shown on the GitHub dashboard among the running releases.
    # dashboard: release

    on:
      push:
        tags:
          - "v*"

    jobs:
      deploy:
        name: deploy (dev)
        uses: ./.github/workflows/deploy.yml
        with:
          environment: dev
    """
        .trimIndent()

/** As countdown-server's, which can also be run by hand. */
val BUMP_RELEASE =
    """
    name: Release
    # dashboard: release
    on:
      push:
        tags: ["v*"]
      workflow_dispatch:
        inputs:
          bump:
            description: Which part of the version to bump
            type: choice
            options: [patch, minor, major]
            default: patch
    """
        .trimIndent()

/** As countdown-server's and countdown's. */
val PROMOTE =
    """
    name: Promote
    # dashboard: release
    on:
      workflow_dispatch:
        inputs:
          tag:
            description: The release to deploy to production, e.g. v1.2.3
            type: string
            required: true

    run-name: Promote ${'$'}{{ inputs.tag }}

    jobs:
      check:
        runs-on: ubuntu-latest
      approve:
        name: approve production
        needs: check
        runs-on: ubuntu-latest
        environment: approve-prod
      deploy:
        needs: [check, approve]
        uses: ./.github/workflows/deploy-compose.yml
    """
        .trimIndent()

/** As the-max-mix's, which makes a stable release of a beta. */
val BETA_PROMOTE =
    """
    name: Promote
    # dashboard: release
    on:
      workflow_dispatch:
        inputs:
          beta:
            description: The beta release to promote (for example v1.2.3-beta)
            required: true
            type: string

    jobs:
      promote:
        runs-on: ubuntu-latest
    """
        .trimIndent()

/** As devi's own, which deploys each push to main. */
val DEPLOY =
    """
    name: Deploy
    # dashboard: release
    on:
      push:
        branches: [ main ]
      workflow_dispatch:

    jobs:
      deploy:
        runs-on: ubuntu-latest
    """
        .trimIndent()
