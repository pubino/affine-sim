"""Sparse normal equations with the Java solver's minimum-local-fill ordering."""

from itertools import combinations
from math import sqrt

Column = list[tuple[int, float]]


class FillHeap:
    def __init__(self, keys: list[int]) -> None:
        self.keys = keys.copy()
        self.nodes = [-1, *range(len(keys))]
        self.positions = list(range(1, len(keys) + 1))
        for index in range(len(keys), 0, -1):
            self.down(index)

    def swap(self, a: int, b: int) -> None:
        left, right = self.nodes[a], self.nodes[b]
        self.nodes[a], self.nodes[b] = right, left
        self.positions[left], self.positions[right] = b, a

    def down(self, index: int) -> None:
        while (child := 2 * index) < len(self.nodes):
            if (
                child + 1 < len(self.nodes)
                and self.keys[self.nodes[child + 1]] < self.keys[self.nodes[child]]
            ):
                child += 1
            if self.keys[self.nodes[index]] <= self.keys[self.nodes[child]]:
                break
            self.swap(index, child)
            index = child

    def up(self, index: int) -> None:
        while index > 1:
            parent = index // 2
            if self.keys[self.nodes[parent]] <= self.keys[self.nodes[index]]:
                break
            self.swap(index, parent)
            index = parent

    def remove(self, node: int) -> None:
        index = self.positions[node]
        replacement = self.nodes.pop()
        if index == len(self.nodes):
            return
        self.nodes[index] = replacement
        self.positions[replacement] = index
        if self.keys[node] < self.keys[replacement]:
            self.down(index)
        else:
            self.up(index)

    def update(self, node: int, key: int, decreasing: bool = False) -> None:
        self.keys[node] = key
        self.up(self.positions[node])
        if not decreasing:
            self.down(self.positions[node])


def symbolic_order(
    columns: list[Column], transpose: list[Column]
) -> tuple[list[int], list[list[int]]]:
    neighbors: list[list[int]] = [[] for _ in transpose]
    for i, incident in enumerate(transpose):
        seen = set()
        for column, _ in incident:
            for row, _ in columns[column]:
                if row > i and row not in seen:
                    seen.add(row)
                    neighbors[i].append(row)
                    neighbors[row].append(i)

    fill = [
        sum(b not in neighbors[a] for a, b in combinations(links, 2))
        for links in neighbors
    ]
    heap = FillHeap(fill)
    permutation: list[int] = []
    pattern: list[list[int]] = []
    while len(heap.nodes) > 1:
        node = heap.nodes[1]
        adjacent = neighbors[node]
        closed = {*adjacent, node}
        group = [node]
        remaining = []
        for neighbor in adjacent:
            links = neighbors[neighbor]
            if len(links) == len(adjacent) and closed.issuperset(links):
                group.append(neighbor)
            else:
                remaining.append(neighbor)
        removed = set(group)
        for index, member in enumerate(group):
            permutation.append(member)
            pattern.append(group[index + 1 :] + remaining)
            heap.remove(member)
        for neighbor in remaining:
            neighbors[neighbor] = [
                link for link in neighbors[neighbor] if link not in removed
            ]

        if fill[node] > 0:
            for index, left in enumerate(remaining):
                linked = set(neighbors[left])
                for right in remaining[index + 1 :]:
                    if right in linked:
                        continue
                    common = [link for link in neighbors[right] if link in linked]
                    for link in common:
                        fill[link] -= 1
                        heap.update(link, fill[link], decreasing=True)
                    fill[left] += len(neighbors[left]) - len(common)
                    fill[right] += len(neighbors[right]) - len(common)
                    neighbors[left].append(right)
                    neighbors[right].append(left)
                    linked.add(right)

        for neighbor in remaining:
            fill[neighbor] -= len(group) * (
                len(neighbors[neighbor]) - len(remaining) + 1
            )
            heap.update(neighbor, fill[neighbor])

    inverse = {row: index for index, row in enumerate(permutation)}
    return permutation, [sorted(inverse[row] for row in entries) for entries in pattern]


class NormalEquations:
    def __init__(self, columns: list[Column], rows: int) -> None:
        transpose: list[Column] = [[] for _ in range(rows)]
        for col, entries in enumerate(columns):
            for row, value in entries:
                transpose[row].append((col, value))
        self.permutation, self.pattern = symbolic_order(columns, transpose)
        inverse = {row: index for index, row in enumerate(self.permutation)}
        self.products: list[list[tuple[int, float, Column]]] = []
        for index, row in enumerate(self.permutation):
            slots = {
                neighbor: slot for slot, neighbor in enumerate(self.pattern[index])
            }
            self.products.append(
                [
                    (
                        col,
                        value,
                        [
                            (slots[inverse[other]], coefficient)
                            for other, coefficient in columns[col]
                            if inverse[other] > index
                        ],
                    )
                    for col, value in transpose[row]
                ]
            )

    def factor(self, squared: list[float]) -> tuple[list[list[float]], list[float]]:
        lower = [[0.0] * len(row) for row in self.pattern]
        diagonal = [0.0] * len(lower)
        for row, terms in enumerate(self.products):
            for col, coefficient, off_diagonal in terms:
                beta = coefficient * squared[col]
                diagonal[row] += coefficient * beta
                for slot, other in off_diagonal:
                    lower[row][slot] += other * beta

        waiting: list[list[int]] = [[] for _ in lower]
        first = [0] * len(lower)
        for row, entries in enumerate(self.pattern):
            consumed = 0.0
            updates: dict[int, float] = {}
            for earlier in reversed(waiting[row]):
                start = first[earlier]
                factor = lower[earlier][start]
                consumed += factor * factor
                tail = self.pattern[earlier]
                if start + 1 < len(tail):
                    first[earlier] += 1
                    waiting[tail[start + 1]].append(earlier)
                    for slot in range(start + 1, len(tail)):
                        target = tail[slot]
                        updates[target] = (
                            updates.get(target, 0.0) + factor * lower[earlier][slot]
                        )
            pivot = sqrt(max(0.0, diagonal[row] - consumed))
            diagonal[row] = pivot
            if entries:
                waiting[entries[0]].append(row)
                for slot, target in enumerate(entries):
                    lower[row][slot] = (
                        (lower[row][slot] - updates.get(target, 0.0)) / pivot
                        if pivot
                        else 0.0
                    )
        return lower, diagonal

    def solve(self, squared: list[float], rhs: list[float]) -> list[float]:
        lower, diagonal = self.factor(squared)
        tolerance = 1e-5 * max(map(abs, rhs)) if 0.0 in diagonal else 0.0
        result = [rhs[row] for row in self.permutation]
        for row, (pivot, entries) in enumerate(
            zip(diagonal, self.pattern, strict=True)
        ):
            if pivot:
                beta = result[row] / pivot
                result[row] = beta
                for target, coefficient in zip(entries, lower[row], strict=True):
                    result[target] -= coefficient * beta
        for row in range(len(result) - 1, -1, -1):
            pivot = diagonal[row]
            if pivot:
                beta = result[row]
                for target, coefficient in zip(
                    self.pattern[row], lower[row], strict=True
                ):
                    beta -= coefficient * result[target]
                result[row] = beta / pivot
            elif abs(result[row]) <= tolerance:
                result[row] = 0.0
        for index, row in enumerate(self.permutation):
            rhs[row] = result[index]
        return rhs
