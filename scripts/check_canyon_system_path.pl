:- encoding(utf8).
:- use_module('../prolog/settlement_client').
:- use_module('../prolog/settlement_dcg').
:- use_module('../prolog/settlement_knowledge', except([resource/3])).
:- use_module('../prolog/settlement_pathfinding').
:- initialization(main, main).

main :-
    with_text_session(9022, register("Canyon A star"), 10, _, verify).

snapshot(In, Out) :-
    send_line(Out, "покажи мир с версией"),
    settlement_client:read_snapshot(In, Line),
    parse_frame(Line, ok(Frame)),
    load_snapshot(Frame).

verify(In, Out) :-
    snapshot(In, Out),
    forall(member(bridge(X,Y,Span), [bridge(66,66,4), bridge(67,80,5), bridge(66,93,4),
                                     bridge(80,64,4), bridge(81,76,4), bridge(83,90,4)]),
           snapshot(verify_bridge_route(X, Y, Span))),
    path_to(cell(72,80), Crossing),
    length(Crossing, 10),
    maplist(=(right), Crossing),
    maplist(move(In, Out), Crossing),
    snapshot(In, Out),
    player(9022,72,80,_,_),
    path_to(cell(85,82), Approach),
    maplist(move(In, Out), Approach),
    snapshot(In, Out),
    path_to(cell(85,84), [down,down]),
    maplist(move(In, Out), [down,down]),
    snapshot(In, Out),
    player(9022,85,84,_,_),
    path_to(cell(96,91), Up),
    append(_, [down,down,down], Up),
    maplist(move(In, Out), Up),
    snapshot(In, Out),
    player(9022,96,91,_,_),
    path_to(cell(96,87), [up,up,up,up]),
    maplist(move(In, Out), [up,up,up,up]),
    snapshot(In, Out),
    player(9022,96,87,_,_),
    length(Up, Steps),
    format('Red: bridge 10 steps; arch 2 steps; ascent path ~d steps; descent 4 steps~n', [Steps]).

verify_bridge_route(X, Y, Span) :-
    retract(player(9022, _, _, Team, Name)),
    West is X - Span,
    East is X + Span,
    assertz(player(9022, West, Y, Team, Name)),
    path_to(cell(East,Y), Route),
    Length is Span * 2,
    length(Route, Length),
    maplist(=(right), Route),
    retract(player(9022, West, Y, Team, Name)),
    assertz(player(9022, East, Y, Team, Name)),
    path_to(cell(West,Y), Return),
    length(Return, Length),
    maplist(=(left), Return).

move(In, Out, Direction) :-
    command(Direction, Command),
    send_line(Out, Command),
    reply(In),
    sleep(0.38).

reply(In) :-
    read_line(In, Line),
    ( sub_string(Line, 0, _, _, "event ") -> reply(In)
    ; sub_string(Line, 0, _, _, "reply v=1 ok ") ).

command(up, "иди вверх").
command(down, "иди вниз").
command(left, "иди влево").
command(right, "иди вправо").
