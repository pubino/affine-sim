"""The Java truss LP and affine scaling iterates shown by AffineCanvas."""

import json
from dataclasses import dataclass
from math import isfinite, sqrt

from web.factor import Column, NormalEquations

PRESETS = (
    "house",
    "struct1",
    "struct6",
    "struct6a",
    "struct8",
    "bridge",
    "bridge2",
    "bridge3",
)
Point = tuple[float, float]
Member = tuple[int, int]
Load = tuple[int, float, float]


@dataclass(frozen=True)
class Structure:
    joints: list[Point]
    members: list[Member]
    loads: list[Load]


def parse_structure(text: str) -> Structure:
    tokens = iter(text.split())
    try:
        size = int(next(tokens))
        if not 3 <= size <= 200:
            raise ValueError
        joints = [(float(next(tokens)), float(next(tokens))) for _ in range(size)]
        count = int(next(tokens))
        if not 1 <= count <= 2000:
            raise ValueError
        members = [(int(next(tokens)), int(next(tokens))) for _ in range(count)]
        load_count = int(next(tokens))
        if not 1 <= load_count <= size:
            raise ValueError
        loads_by_joint = {
            int(next(tokens)): (float(next(tokens)), float(next(tokens)))
            for _ in range(load_count)
        }
        loads = [(i, fx, fy) for i, (fx, fy) in loads_by_joint.items()]
        if (
            next(tokens, None) is not None
            or any(not isfinite(coordinate) for joint in joints for coordinate in joint)
            or any(
                not (0 <= a < size and 0 <= b < size) or joints[a] == joints[b]
                for a, b in members
            )
            or any(
                not (2 <= i < size and isfinite(fx) and isfinite(fy))
                for i, fx, fy in loads
            )
            or not any(fx or fy for _, fx, fy in loads)
        ):
            raise ValueError
    except (ValueError, StopIteration) as error:
        raise ValueError("Could not read the structure data.") from error
    return Structure(joints, members, loads)


def product(left: list[float], right: list[float]) -> float:
    result = 0.0
    for a, b in zip(left, right, strict=True):
        result += a * b
    return result


def multiply(columns: list[Column], x: list[float], rows: int) -> list[float]:
    result = [0.0] * rows
    for column, value in zip(columns, x, strict=True):
        for row, coefficient in column:
            result[row] += coefficient * value
    return result


class Simulation:
    def __init__(self, structure: Structure, rate: float) -> None:
        if type(rate) not in (int, float) or not 0 < rate < 1:
            raise ValueError("Use a step length strictly between zero and one.")
        self.structure = structure
        self.rate = rate
        self.iteration = 0
        self.done = False
        self.augmented = 1e30

        free = len(structure.joints) - 2
        self.balance = [0.0] * (2 * free)
        for joint, x, y in structure.loads:
            self.balance[joint - 2] = -x
            self.balance[free + joint - 2] = -y

        columns: list[Column] = []
        self.costs: list[float] = []
        for a, b in structure.members:
            x1, y1 = structure.joints[a]
            x2, y2 = structure.joints[b]
            dx, dy = x2 - x1, y2 - y1
            length = sqrt(dx * dx + dy * dy)
            column = [
                (joint - 2 + offset, signed / length)
                for offset, component in ((0, dx), (free, dy))
                for joint, signed in ((a, component), (b, -component))
                if joint >= 2
            ]
            columns.extend((column, [(row, -coef) for row, coef in column]))
            self.costs.extend((length, length))
        self.columns = columns
        self.rows = len(self.balance)
        self.count = len(columns)

        initial = [max(map(abs, self.balance))] * self.count
        structural = multiply(columns, initial, self.rows)
        residual = [
            rhs - value for rhs, value in zip(self.balance, structural, strict=True)
        ]
        self.matrix = [
            *columns,
            *([(row, value)] for row, value in enumerate(residual)),
        ]
        # The Java transpose multiply accumulates terms in constraint-row order.
        self.projection = [sorted(column) for column in self.matrix]
        self.objective = [*self.costs, *([100 * max(self.costs)] * self.rows)]
        self.x = [*initial, *([1.0] * self.rows)]
        self.normal = NormalEquations(self.matrix, self.rows)

    def advance(self, steps: int) -> None:
        if type(steps) is not int or not 1 <= steps <= 8:
            raise ValueError("Use 1 to 8 iterations per update.")
        for _ in range(steps):
            if self.done:
                return
            squared = [value * value for value in self.x]
            weighted = [s * c for s, c in zip(squared, self.objective, strict=True)]
            dual = self.normal.solve(
                squared, multiply(self.matrix, weighted, self.rows)
            )
            direction = []
            for square, cost, column in zip(
                squared, self.objective, self.projection, strict=True
            ):
                projected = 0.0
                for row, coefficient in column:
                    projected += coefficient * dual[row]
                direction.append(square * (cost - projected))
            scale = (
                max(
                    0.0,
                    *(dx / value for dx, value in zip(direction, self.x, strict=True)),
                )
                / self.rate
            )
            if scale == 0:
                raise ValueError("The solver found no positive step scale.")
            candidate = [
                value - dx / scale for value, dx in zip(self.x, direction, strict=True)
            ]
            objective = product(self.objective, candidate)
            if not isfinite(objective) or not all(value > 0 for value in candidate):
                raise ValueError("The optimizer exceeded its numerical range.")
            # The Java stopping test retains the last painted force.
            if (self.augmented - objective) / (objective + 1) <= 1e-7:
                self.done = True
                return
            self.x, self.augmented = candidate, objective
            self.iteration += 1

    def frame(self) -> tuple[int, float, float, float, bool, list[tuple[float, float]]]:
        forces = self.x[: self.count]
        actual = multiply(self.columns, forces, self.rows)
        return (
            self.iteration,
            product(self.costs, forces),
            self.augmented if self.iteration else product(self.objective, self.x),
            max(
                abs(value - rhs)
                for value, rhs in zip(actual, self.balance, strict=True)
            ),
            self.done,
            list(zip(forces[::2], forces[1::2], strict=True)),
        )

    def reference(self) -> tuple[list[Point], list[Member], list[Load]]:
        return (self.structure.joints, self.structure.members, self.structure.loads)


def create(parameters: str, data: str) -> Simulation:
    rate = json.loads(parameters)
    if type(rate) not in (int, float):
        raise ValueError("Enter a numeric step length.")
    return Simulation(parse_structure(data), rate)
