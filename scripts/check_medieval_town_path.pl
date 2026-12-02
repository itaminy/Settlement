:- encoding(utf8).
:- use_module('../prolog/settlement_client').
:- use_module('../prolog/settlement_dcg').
:- use_module('../prolog/settlement_knowledge', except([resource/3])).
:- use_module('../prolog/settlement_pathfinding').
:- initialization(main, main).

main :-
    with_text_session(9563, register("Town A star"), 10, _, verify).

verify(In, Out) :-
    send_line(Out, "покажи мир с версией"),
    settlement_client:read_snapshot(In, Line),
    parse_frame(Line, ok(Frame)),
    load_snapshot(Frame),
    construction_terrain(terrain(Map, _)),
    settlement_pathfinding:astar(cell(76,23), Map, [cell(82,11)], [up|IntoTown]),
    settlement_pathfinding:astar(cell(82,11), Map, [cell(76,23)], OutOfTown),
    \+ settlement_pathfinding:walkable(Map, cell(75,22)),
    \+ settlement_pathfinding:walkable(Map, cell(77,22)),
    length([up|IntoTown], EnterSteps),
    length(OutOfTown, ExitSteps),
    format('Town gate A*: ~d steps into town, ~d steps back~n', [EnterSteps, ExitSteps]).
