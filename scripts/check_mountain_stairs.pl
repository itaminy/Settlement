:- encoding(utf8).
:- use_module('../prolog/settlement_client').
:- use_module('../prolog/settlement_dcg').
:- use_module('../prolog/settlement_knowledge', except([resource/3])).
:- use_module('../prolog/settlement_pathfinding').
:- initialization(main, main).

main :-
    with_text_session(9003, register("Mountain A star"), 10, _, verify).

snapshot(In, Out) :-
    send_line(Out, "покажи мир с версией"),
    settlement_client:read_snapshot(In, Line),
    parse_frame(Line, ok(Frame)),
    load_snapshot(Frame).

verify(In, Out) :-
    snapshot(In, Out),
    path_to(cell(10,56), Up),
    is_list(Up),
    append(_, [down,down,down], Up),
    length(Up, Length),
    format('A* ascent from red spawn: ~d steps~n', [Length]),
    maplist(move(In, Out), Up),
    snapshot(In, Out),
    bot_identity(9003, _),
    player(9003,10,56,_,_),
    path_to(cell(10,53), Down),
    Down = [up,up,up],
    maplist(move(In, Out), Down),
    snapshot(In, Out),
    player(9003,10,53,_,_),
    writeln('A* descent: 3 accepted moves'),
    path_to(cell(20,58), Approach),
    is_list(Approach),
    maplist(move(In, Out), Approach),
    snapshot(In, Out),
    path_to(cell(20,56), Portal),
    Portal = [up,up],
    maplist(move(In, Out), Portal),
    snapshot(In, Out),
    player(9003,20,56,_,_),
    writeln('A* rock arch: 2 accepted moves through the portal').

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
