# Affine Scaling Visualization

[Run in your browser](https://pubino.github.io/affine-sim/).

The browser port includes all eight Java structure files. It uses the same
tension and compression variables, artificial-variable penalty, sparse
normal equations, and stopping rule. The final display shows the last
iterate Java paints. **Strength** changes member thickness, and **Step**
advances the optimizer by one displayed iteration.

Preview with `docker-compose up --build preview` on http://localhost:8000.
Run the Java comparison, Python checks, and Chromium tests with
`docker-compose run --build --rm test`. Run the JavaScript checks with
`docker-compose run --build --rm js-check`.


Part of [Prof. Robert Vanderbei's Java Applications](https://pubino.github.io/vanderbei-apps#affine-sim).

A Java application for visualizing the affine scaling interior point method applied to structural optimization problems by Professor Robert Vanderbei, Princeton University.

## Overview

This application demonstrates the affine scaling algorithm for solving linear programming problems, specifically applied to truss structure optimization. The visualization shows how the algorithm iteratively finds the optimal structural design using interior point methods.

The affine scaling method is an interior point algorithm that:
- Stays strictly inside the feasible region
- Scales the problem at each iteration based on current variable values
- Follows a path toward optimality while maintaining feasibility

## Features

- Animated visualization of affine scaling iterations
- Multiple example structures (house, bridges, trusses)
- Configurable step length parameter
- Adjustable strength parameter
- Results displayed in output panel

## Requirements

- Java 14+ (for running the JAR)
- Java 14+ with `jpackage` (for building macOS app bundle)

## Building

```bash
# Build the JAR file
make jar

# Build macOS .app bundle (unsigned)
make app
```

## Running

```bash
# Run the JAR
make run

# Or run directly
java -jar dist/AffineScaling.jar
```

## Usage

1. Select a structure file from the dropdown (house, struct, bridge variants)
2. Set the step length parameter (default 0.9, controls convergence speed)
3. Set the strength parameter for visualization
4. Click "Solve" to start the optimization
5. Click "Stop" to halt the animation
6. View results (minimum weight, force values) in the output panel

## Data File Format

Structure files (`.data`) define the optimization problem:
```
<number of nodes>
<x1> <y1>        # Node coordinates
<x2> <y2>
...
<number of members>
<node_i> <node_j>  # Member connections (0-indexed)
...
<number of loads>
<node> <fx> <fy>   # Applied forces
```

## Example Structures

- `house.data` - Simple house-shaped truss
- `struct1.data`, `struct6.data`, `struct6a.data`, `struct8.data` - Various truss configurations
- `bridge.data`, `bridge2.data`, `bridge3.data` - Bridge structures

## Project Structure

```
affine-sim/
├── affine_animate/
│   ├── Affine.java        # Main application and algorithm
│   ├── house.data         # Example structure files
│   ├── struct*.data
│   └── bridge*.data
├── myutil/
│   ├── AppletFrame.java   # Applet-to-Frame wrapper
│   ├── FileIO.java        # File I/O utilities
│   ├── Format.java        # Number formatting
│   ├── GL.java            # Graphics library helpers
│   ├── GridPanel.java     # Grid layout panel
│   ├── Memory.java        # Memory utilities
│   └── SL.java            # String parsing utilities
├── Makefile               # Build configuration
└── .github/workflows/     # CI/CD configuration
```

## Algorithm

The affine scaling method solves the structural optimization LP:
- **Decision variables**: Member cross-sectional areas (strengths)
- **Objective**: Minimize total material (sum of length × area)
- **Constraints**: Equilibrium equations at each node, stress limits

At each iteration, the algorithm:
1. Computes a scaling matrix based on current variable values
2. Projects the gradient onto the feasible direction
3. Takes a step of length α (step length parameter) toward optimality
4. Repeats until convergence
