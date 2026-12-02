:- encoding(utf8).
:- use_module('../prolog/settlement_client').
:- use_module('../prolog/settlement_dcg').
:- use_module('../prolog/settlement_knowledge', except([resource/3])).
:- use_module('../prolog/settlement_pathfinding').
:- initialization(main, main).

cells([], []).
cells([XAtom,YAtom|Rest], [cell(X,Y)|Cells]) :-
    atom_number(XAtom, X),
    atom_number(YAtom, Y),
    cells(Rest, Cells).

main(Args) :-
    cells(Args, [Mountain, Canyon, OasisA, OasisB, WestWall, EastWall]),
    with_text_session(9100, register("Southern A star"), 10, _,
                      verify([Mountain,Canyon,OasisA,OasisB], [WestWall,EastWall])).

verify(Goals, Walls, In, Out) :-
    send_line(Out, "покажи мир с версией"),
    settlement_client:read_snapshot(In, Line),
    parse_frame(Line, ok(Frame)),
    load_snapshot(Frame),
    construction_terrain(terrain(Map, _)),
    forall(member(cell(X,Y), Walls),
           ( obstacle(X,Y,_),
             \+ settlement_pathfinding:walkable(Map, cell(X,Y)),
             path_to(cell(X,Y), no_path)
           )),
    forall(member(Goal, Goals),
           ( path_to(Goal, Route),
             length(Route, Length),
             Length > 0,
             format('Southern A*: ~w ~d steps~n', [Goal, Length])
           )).
