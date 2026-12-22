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

/** As countdown's: a job with variants, and one which calls another workflow and has an expression in its name. */
val COUNTDOWN_RELEASE =
    """
    name: Release
    # dashboard: release
    on:
      push:
        tags: ["v*"]
    jobs:
      verify-tag:
        runs-on: ubuntu-latest
      build-python:
        runs-on: ubuntu-latest
      build-image:
        name: build ${'$'}{{ matrix.image }} (${'$'}{{ matrix.platform }})
        needs: [ verify-tag, build-python ]
        strategy:
          matrix:
            image: [ renderer, providers ]
            platform: [ linux/amd64, linux/arm64 ]
      publish-image:
        name: publish ${'$'}{{ matrix.image }}
        needs: build-image
        strategy:
          matrix:
            image: [ renderer, providers ]
      release:
        needs: [ build-python, publish-image ]
      deploy:
        name: deploy (${'$'}{{ vars.ENVIRONMENT }})
        needs: publish-image
        uses: ./.github/workflows/deploy.yml
    """
        .trimIndent()

val COUNTDOWN_DEPLOY =
    """
    name: Deploy to an environment
    on:
      workflow_call:
    jobs:
      deploy:
        name: deploy (${'$'}{{ inputs.environment }})
        runs-on: ubuntu-latest
    """
        .trimIndent()

/** As the-max-mix's, one of whose jobs calls a workflow with two in a row. */
val MAX_MIX_RELEASE =
    """
    name: Release
    # dashboard: release
    on:
      push:
        tags: ["v*"]
    jobs:
      check:
        runs-on: ubuntu-latest
      bundle:
        needs: check
        uses: ./.github/workflows/bundle.yml
      wizard:
        needs: check
      publish:
        needs: [check, bundle, wizard]
    """
        .trimIndent()

val MAX_MIX_BUNDLE =
    """
    name: Bundle
    on:
      workflow_call:
    jobs:
      artefacts:
        runs-on: ubuntu-latest
      bundle:
        needs: artefacts
    """
        .trimIndent()
